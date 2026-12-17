package com.jellyai;
import com.jellyai.conversation.*;
import com.jellyai.gateway.ModelGateway;
import com.jellyai.context.SyntheticContext;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class ConversationWorkerTest {
 AttemptLifecycle lifecycle=mock(AttemptLifecycle.class);
 UUID owner=UUID.randomUUID(),attempt=UUID.randomUUID();
 AttemptLifecycle.Claim claim=new AttemptLifecycle.Claim(owner,attempt,UUID.randomUUID());
 AttemptLifecycle.Dispatch dispatch=new AttemptLifecycle.Dispatch(claim,new SyntheticContext.Envelope("{}",2,"jelly-canon-v1",SyntheticContext.HASH),Instant.now().plusSeconds(120),120_000_000_000L,UUID.randomUUID());
 ModelGateway.Result result=new ModelGateway.Result(ModelGateway.Kind.COMPLETE,"ok",null,new ModelGateway.Usage(ModelGateway.UsageKind.KNOWN,2,2));
  void available(){
  when(lifecycle.initiate(eq(dispatch),any())).thenAnswer(call->{
   Thread.startVirtualThread(call.getArgument(1,Runnable.class));
   return true;
  });when(lifecycle.nextQueued()).thenReturn(Optional.of(attempt));when(lifecycle.claim(attempt)).thenReturn(Optional.of(claim));when(lifecycle.prepareWorker(claim)).thenReturn(Optional.of(dispatch));}
 @Test void tickRecoversThenDispatchesExactlyOnceAndFinishesCachedResult(){
  available();var gateway=mock(ModelGateway.class);when(gateway.generate(any(),any(),any())).thenReturn(result);
  try(var worker=new ConversationWorker(lifecycle,gateway,Runnable::run)){worker.tick();}
  verify(lifecycle).recover();verify(gateway,times(1)).generate(eq(dispatch.envelope()),eq(dispatch.deadline()),any());verify(lifecycle).finish(eq(dispatch),eq(result),anyLong());
 }
 @Test void missingAdmissionNeverCallsGateway(){
  when(lifecycle.nextQueued()).thenReturn(Optional.of(attempt));when(lifecycle.claim(attempt)).thenReturn(Optional.of(claim));when(lifecycle.prepareWorker(claim)).thenReturn(Optional.empty());var gateway=mock(ModelGateway.class);
  try(var worker=new ConversationWorker(lifecycle,gateway,Runnable::run)){worker.tick();}verify(lifecycle).recover();verifyNoInteractions(gateway);
 }
 @Test void rejectedExecutorReleasesCertifiedNonDispatch(){
  available();var gateway=mock(ModelGateway.class);
  try(var worker=new ConversationWorker(lifecycle,gateway,task->{throw new RejectedExecutionException("fixture");})){worker.tick();}
  verify(lifecycle).rejectDispatch(dispatch);verifyNoInteractions(gateway);
 }
 @Test void heartbeatRemainsIndependentOfGatewayWaitAndFencesCancelSignal() throws Exception {
  available();when(lifecycle.renew(claim)).thenReturn(false);var entered=new CountDownLatch(1);var release=new CountDownLatch(1);var finished=new CountDownLatch(1);var cancellation=new AtomicBoolean();
  ModelGateway gateway=(request,deadline,cancel)->{entered.countDown();try{assertTrue(release.await(3,TimeUnit.SECONDS));}catch(InterruptedException e){Thread.currentThread().interrupt();}cancellation.set(cancel.getAsBoolean());return result;};
  doAnswer(invocation->{finished.countDown();return false;}).when(lifecycle).finish(eq(dispatch),eq(result),anyLong());
  try(var pool=Executors.newSingleThreadExecutor();var worker=new ConversationWorker(lifecycle,gateway,pool)){
   worker.tick();assertTrue(entered.await(2,TimeUnit.SECONDS),"Gateway must start outside tick transaction");worker.heartbeat();verify(lifecycle).renew(claim);release.countDown();assertTrue(finished.await(2,TimeUnit.SECONDS));assertTrue(cancellation.get());
  }
 }
}
