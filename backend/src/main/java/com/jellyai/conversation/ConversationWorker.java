package com.jellyai.conversation;

import com.jellyai.gateway.ModelGateway;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;

/** One persisted generation path. Tick/heartbeat never wait for gateway completion. */
public class ConversationWorker implements AutoCloseable {
 private record Running(AttemptLifecycle.Dispatch dispatch,AtomicBoolean cancelled){}
 private final AttemptLifecycle lifecycle;
 private final ModelGateway gateway;
 private final Executor executor;
 private final java.util.function.Supplier<java.time.Instant> timeSource;
 private final java.util.function.Consumer<java.util.Map<String,Object>> capture;
 private final ConcurrentHashMap<UUID,Running> running=new ConcurrentHashMap<>();
 private final AtomicBoolean closed=new AtomicBoolean();
 public ConversationWorker(AttemptLifecycle lifecycle,ModelGateway gateway,Executor executor){this(lifecycle,gateway,executor,lifecycle::toolNow);}
 public ConversationWorker(AttemptLifecycle lifecycle,ModelGateway gateway,Executor executor,java.util.function.Supplier<java.time.Instant> timeSource){
  this(lifecycle,gateway,executor,timeSource,ignored->{});
 }
 public ConversationWorker(AttemptLifecycle lifecycle,ModelGateway gateway,Executor executor,java.util.function.Supplier<java.time.Instant> timeSource,java.util.function.Consumer<java.util.Map<String,Object>> capture){
  this.capture=capture;
  this.lifecycle=lifecycle;this.gateway=gateway;this.executor=executor;this.timeSource=timeSource;
 }
 @Scheduled(fixedDelay=500)
 public void tick(){
  if(closed.get())return;
  lifecycle.recover();
  var next=lifecycle.nextQueued();if(next.isEmpty())return;
  var claim=lifecycle.claim(next.get());if(claim.isEmpty())return;
  var admitted=lifecycle.prepareWorker(claim.get());if(admitted.isEmpty())return;
  var work=new Running(admitted.get(),new AtomicBoolean());
  if(running.putIfAbsent(claim.get().attemptId(),work)!=null){
   lifecycle.forgetPending(work.dispatch());
   throw new IllegalStateException("Duplicate local dispatch");
  }
  try{executor.execute(()->execute(work));}
  catch(RejectedExecutionException rejected){
   if(!running.remove(claim.get().attemptId(),work))throw rejected;
   try { lifecycle.rejectDispatch(work.dispatch()); }
   finally { lifecycle.forgetPending(work.dispatch()); }
  }
 }
 private void execute(Running work){
  var dispatch=work.dispatch();
  try {
   if(closed.get() || work.cancelled().get())return;
   long started=System.nanoTime();
   var invocation=new FutureTask<>(()->gateway.generate(dispatch.envelope(),dispatch.deadline(),
       ()->closed.get()||work.cancelled().get()));
   if(!lifecycle.initiate(dispatch,invocation))return;
   ModelGateway.Result result;
   try {
    result=invocation.get();
   } catch(InterruptedException interrupted){
    work.cancelled().set(true);
    Thread.currentThread().interrupt();
    return; // Recovery settles uncertain work after lease expiry.
   } catch(ExecutionException failure){
    if(failure.getCause() instanceof Error error)throw error;
    result=new ModelGateway.Result(ModelGateway.Kind.FAILURE,null,"INTERNAL_ERROR",ModelGateway.Usage.unknown());
   }
   if(result!=null&&(result.kind()==ModelGateway.Kind.TOOL_BATCH||!result.calls().isEmpty())){
    if(lifecycle.offline(dispatch)){
     new OfflineLoop(lifecycle,dispatch,gateway,()->closed.get()||work.cancelled().get(),started,timeSource,capture).run(result);
    }else lifecycle.finish(dispatch,new ModelGateway.Result(ModelGateway.Kind.FAILURE,null,
       "UNEXPECTED_TOOL_PROPOSAL",ModelGateway.Usage.unknown()),System.nanoTime()-started);
   }else lifecycle.finish(dispatch,result,System.nanoTime()-started);
  } finally {
   lifecycle.forgetPending(dispatch);
   running.remove(dispatch.claim().attemptId(),work);
  }
 }
 @Scheduled(fixedDelay=10000)
 public void heartbeat(){
  for(var work:running.values()){
   try{if(!lifecycle.renew(work.dispatch().claim()))work.cancelled().set(true);}
   catch(RuntimeException unavailable){work.cancelled().set(true);}
  }
 }
 public void close(){closed.set(true);for(var work:running.values())work.cancelled().set(true);}
}
