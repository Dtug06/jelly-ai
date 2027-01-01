package com.jellyai.conversation;

import com.jellyai.account.OwnerFence;
import jakarta.servlet.http.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.json.JsonMapper;
import static java.nio.charset.StandardCharsets.UTF_8;

@RestController
@Profile("synthetic-memory")
@ConditionalOnWebApplication(type=ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(name="jelly.s3.offline",havingValue="true")
final class AnswerObserver {
    private final OwnerFence fence;
    private final ConversationStore store;
    private final JdbcClient db;
    private final Map<UUID,Slot> slots=new ConcurrentHashMap<>();
    private static final JsonMapper JSON=new JsonMapper();
    private static final String RESYNC="event: resync_required\ndata: {}\n\n";

    AnswerObserver(OwnerFence fence,ConversationStore store,JdbcClient db){
        this.fence=fence;this.store=store;this.db=db;
    }

    // BUFFERED_VALIDATED has exactly one replayable event. Never retain terminal bytes.
    private record Slot(UUID owner,UUID attempt,HttpSession session,String generation,long epoch,
                        long started,String start) {
        void authenticate(){
            int ttl=session.getMaxInactiveInterval();
            if(!generation.equals(session.getId()) ||
                ttl>0 && System.currentTimeMillis()-session.getLastAccessedTime()>=ttl*1000L ||
                !(session.getAttribute("SPRING_SECURITY_CONTEXT") instanceof SecurityContext context) ||
                context.getAuthentication()==null || !context.getAuthentication().isAuthenticated() ||
                !owner.equals(context.getAuthentication().getPrincipal()))
                throw new ConversationFault(401,"UNAUTHENTICATED");
        }
    }
    private long epoch(UUID owner){
        return db.sql("SELECT s.epoch FROM settings s JOIN account a ON a.id=s.owner WHERE s.owner=? AND a.status='ACTIVE'")
            .param(owner).query(Long.class).single();
    }
    private static String frame(UUID attempt,int seq,String type,Map<String,Object> fields){
        var payload=new LinkedHashMap<>(fields);
        payload.put("attemptId",attempt);payload.put("eventSeq",seq);
        return "id: "+seq+"\nevent: "+type+"\ndata: "+JSON.writeValueAsString(payload)+"\n\n";
    }
    private static boolean active(String state){
        return state.equals("QUEUED")||state.equals("RUNNING");
    }
    private Slot attach(UUID owner,UUID attempt,HttpSession session,long cursor){
        var snapshot=store.snapshot(owner,attempt);
        var previous=slots.get(attempt);
        if(previous!=null && !previous.generation.equals(session.getId())){
            try{previous.authenticate();}
            catch(IllegalStateException|ConversationFault expired){slots.remove(attempt,previous);previous=null;}
            if(previous!=null)throw new ConversationFault(429,"OBSERVER_LIMIT");
        }
        long now=System.nanoTime(),policy=epoch(owner);
        boolean replay=previous!=null && previous.epoch==policy && now-previous.started<30_000_000_000L;
        String start=RESYNC;
        if(active(snapshot.status()) && cursor<=1 && (cursor==0||replay)){
            start=replay?previous.start:frame(attempt,1,"start",Map.of("status",snapshot.status(),"capability","BUFFERED_VALIDATED"));
        }
        var slot=new Slot(owner,attempt,session,session.getId(),policy,replay?previous.started:now,start);
        slot.authenticate();
        slots.put(attempt,slot);
        return slot;
    }

    // The client accepts only SSE. Explicitly negotiate JSON for pre-attachment failures.
    @ExceptionHandler(RuntimeException.class)
    org.springframework.http.ResponseEntity<?> denied(RuntimeException error){
        int status=error instanceof ConversationFault fault?fault.status():error instanceof IllegalArgumentException?400:503;
        String code=switch(status){
            case 400 -> "INVALID_INPUT";
            case 401 -> "UNAUTHENTICATED";
            case 404 -> "NOT_FOUND";
            case 429 -> "OBSERVER_LIMIT";
            default -> "SERVICE_UNAVAILABLE";
        };
        return org.springframework.http.ResponseEntity.status(status).header("Cache-Control","no-store")
            .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
            .body(Map.of("code",code,"message",status==404?"Resource not found":"Observer unavailable",
                         "requestId",UUID.randomUUID(),"retryable",status==503));
    }

    @GetMapping("/api/v1/chat/attempts/{id}/events")
    void events(Authentication auth,@PathVariable String id,HttpServletRequest request,HttpServletResponse response)
            throws IOException {
        var values=Collections.list(request.getHeaders("Last-Event-ID"));
        if(values.size()>1 || !values.isEmpty()&&!values.getFirst().matches("0|[1-9][0-9]{0,17}"))
            throw new IllegalArgumentException("Invalid cursor");
        long cursor=values.isEmpty()?0:Long.parseLong(values.getFirst());
        UUID owner=(UUID)auth.getPrincipal(),attempt=UUID.fromString(id);
        if(!attempt.toString().equalsIgnoreCase(id))throw new IllegalArgumentException("Invalid attempt");
        var session=request.getSession(false);
        var slot=fence.withOwner(owner,()->attach(owner,attempt,session,cursor));
        try {
            response.setContentType("text/event-stream;charset=UTF-8");
            response.setHeader("Cache-Control","no-store");
            response.setHeader("X-Accel-Buffering","no");

            var async=request.startAsync(request,response);
            try {
                // No application queue. A single producer checks container readiness
                // on every tick and disconnects on the first backpressure signal.
                async.setTimeout(0);
                var output=response.getOutputStream();
                var writable=new java.util.concurrent.CountDownLatch(1);
                output.setWriteListener(new jakarta.servlet.WriteListener(){
                    public void onWritePossible(){writable.countDown();}
                    public void onError(Throwable error){detach(slot);}
                });
                async.start(()->observe(slot,cursor,output,async,writable));
            }catch(IOException|RuntimeException failed){async.complete();throw failed;}
        }catch(IOException|RuntimeException failed){detach(slot);throw failed;}
    }

    private void detach(Slot slot){
        slots.computeIfPresent(slot.attempt,(id,current)->current==slot?null:current);
    }
    private enum Result { IDLE, SENT, LAST, DROP }
    private void observe(Slot slot,long cursor,jakarta.servlet.ServletOutputStream output,
                         jakarta.servlet.AsyncContext async,java.util.concurrent.CountDownLatch writable){
        long heartbeat=System.nanoTime()+15_000_000_000L;
        boolean first=true;
        try{
            if(!writable.await(1,java.util.concurrent.TimeUnit.SECONDS))return;
            while(slots.get(slot.attempt)==slot){
                boolean initial=first,beat=System.nanoTime()>=heartbeat;
                if(!output.isReady())return;
                Result result=fence.withOwner(slot.owner,()->publish(slot,output,initial&&cursor==0,beat));
                if(result==Result.DROP)return;
                // Bytes accepted by a ready nonblocking transport are already published.
                // Never hold owner/session authority while draining the transport.
                if(result!=Result.IDLE)output.flush();
                if(result==Result.LAST)return;
                first=false;
                if(beat)heartbeat=System.nanoTime()+15_000_000_000L;
                Thread.sleep(250);
            }
        }catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
        catch(IOException|RuntimeException unavailable){/* observer only; client polls */}
        finally{detach(slot);async.complete();}
    }

    private Result publish(Slot slot,jakarta.servlet.ServletOutputStream output,boolean initial,boolean beat){
        if(slots.get(slot.attempt)!=slot)return Result.DROP;
        slot.authenticate();
        var snapshot=store.snapshot(slot.owner,slot.attempt);
        if(slot.epoch!=epoch(slot.owner))return Result.DROP;
        boolean terminal=!active(snapshot.status());
        String data=initial?slot.start:"";
        if(RESYNC.equals(slot.start)){data=RESYNC;terminal=true;}
        else if(terminal)data+=finish(snapshot);
        else if(beat)data+=": heartbeat\n\n";
        if(data.isEmpty())return Result.IDLE;
        byte[] bytes=data.getBytes(UTF_8);
        if(bytes.length>16384 || !snapshot.equals(store.snapshot(slot.owner,slot.attempt)) ||
           slot.epoch!=epoch(slot.owner))return Result.DROP;
        synchronized(slot.session){
            fence.requireOpen(slot.owner);
            slot.authenticate();
            if(slots.get(slot.attempt)!=slot||!output.isReady())return Result.DROP;
            try{output.write(bytes);}
            catch(IOException disconnected){return Result.DROP;}
        }
        return terminal?Result.LAST:Result.SENT;
    }

    static String finish(ConversationStore.Snapshot current){
        UUID id=current.attemptId();
        if(current.status().equals("CANCELLED"))return frame(id,2,"cancelled",Map.of("status","CANCELLED"));
        if(current.status().equals("FAILED"))return frame(id,2,"error",Map.of("status","FAILED","code",current.error().code()));
        if(current.message()==null || current.sources().size()!=1 ||
            !(current.sources().getFirst() instanceof SyntheticTools.Source source))return RESYNC;
        String text=current.message().text();
        if(!(source.sourceId().equals("S1")&&text.equals("The exhibit opens at 09:00.") ||
             source.sourceId().equals("WX1")&&text.equals("24 °C")))return RESYNC;
        return frame(id,2,"delta",Map.of("text",text))+
            frame(id,3,"done",Map.of("messageId",current.message().id(),"status","COMPLETED"));
    }
}
