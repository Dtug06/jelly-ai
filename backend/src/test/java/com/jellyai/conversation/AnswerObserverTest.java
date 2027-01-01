package com.jellyai.conversation;

import java.time.Instant;
import jakarta.servlet.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.mockito.Mockito.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AnswerObserverTest {
    @Test void rejectsLateUnsupportedClaimsAndLostAuthority(){
        var message=new ConversationStore.MessageView(UUID.randomUUID(),"The exhibit opens at 09:00.",Instant.EPOCH);
        var source=new SyntheticTools.Source("S1","PRIVATE","https://example.test/",null,null,null,null);
        var id=UUID.randomUUID();
        var turn=UUID.randomUUID();
        var valid=AnswerObserver.finish(new ConversationStore.Snapshot(id,turn,"COMPLETED",message,null,List.of(source)));
        assertTrue(valid.contains("event: done")&&valid.contains(message.text()));
        assertFalse(valid.contains("PRIVATE")||valid.contains("https:"));
        var altered=new ConversationStore.MessageView(message.id(),message.text()+" unsupported",message.createdAt());
        for(var rejected:List.of(
                new ConversationStore.Snapshot(id,turn,"COMPLETED",altered,null,List.of(source)),
                new ConversationStore.Snapshot(id,turn,"COMPLETED",message,null,List.of()),
                new ConversationStore.Snapshot(id,turn,"COMPLETED",message,null,List.of(source,source)))){
            assertEquals("event: resync_required\ndata: {}\n\n",AnswerObserver.finish(rejected));
        }
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"cancel","revoke","logout","terminal","drain-cancel","drain-revoke","drain-logout","drain-terminal"})
    void slowReaderCannotHoldOwnerOrReceiveLateBytes(String event)throws Exception{
        boolean drain=event.startsWith("drain-");
        var owner=UUID.randomUUID();
        var id=UUID.randomUUID();
        var gate=new com.jellyai.account.OwnerFence();
        var store=mock(ConversationStore.class);
        var state=new AtomicReference<>(new ConversationStore.Snapshot(id,id,"RUNNING",null,null,List.of()));
        when(store.snapshot(owner,id)).thenAnswer(i->state.get());
        var db=mock(org.springframework.jdbc.core.simple.JdbcClient.class,RETURNS_DEEP_STUBS);
        var epoch=new AtomicLong(1);
        when(db.sql(anyString()).param(owner).query(Long.class).single()).thenAnswer(i->epoch.get());
        var observer=new AnswerObserver(gate,store,db);
        var request=new org.springframework.mock.web.MockHttpServletRequest();
        request.setAsyncSupported(true);
        var session=request.getSession();
        var auth=org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(owner,null,List.of());
        session.setAttribute("SPRING_SECURITY_CONTEXT",new org.springframework.security.core.context.SecurityContextImpl(auth));
        var stalled=new CountDownLatch(1);
        var release=new CountDownLatch(1);
        var writes=new AtomicInteger();
        var closed=new CountDownLatch(1);
        var response=new org.springframework.mock.web.MockHttpServletResponse(){
            final ServletOutputStream stream=new ServletOutputStream(){
                int probes;
                public boolean isReady(){
                    if(drain && ++probes<=3)return true;
                    stalled.countDown();
                    return false;
                }
                public void flush()throws java.io.IOException{
                    stalled.countDown();
                    try{release.await();}catch(InterruptedException e){throw new java.io.IOException(e);}
                }
                public void write(byte[] bytes)throws java.io.IOException{
                    if(!drain){super.write(bytes);return;}
                    writes.incrementAndGet();
                    assertTrue(new String(bytes,java.nio.charset.StandardCharsets.UTF_8).contains("event: start"));
                }
                public void setWriteListener(WriteListener l){
                    try{l.onWritePossible();}catch(java.io.IOException e){throw new AssertionError(e);}
                }
                public void write(int b)throws java.io.IOException{
                    stalled.countDown();
                    try{release.await();}catch(InterruptedException e){throw new java.io.IOException(e);}
                    writes.incrementAndGet();
                }
            };
            public ServletOutputStream getOutputStream(){return stream;}
        };
        var req=spy(request);
        var async=mock(AsyncContext.class);
        doReturn(async).when(req).startAsync(req,response);
        doAnswer(i->{Thread.startVirtualThread(i.getArgument(0,Runnable.class));return null;}).when(async).start(any());
        doAnswer(i->{closed.countDown();return null;}).when(async).complete();
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()){
            var worker=pool.submit(()->{observer.events(auth,id.toString(),req,response);return true;});
            try{
                assertTrue(stalled.await(3,TimeUnit.SECONDS),"stream reached backpressure");
                var action=pool.submit(()->gate.withOwner(owner,()->{
                    switch(event.replace("drain-","")){
                        case "logout" -> session.invalidate();
                        case "revoke" -> epoch.incrementAndGet();
                        case "cancel" -> state.set(new ConversationStore.Snapshot(id,id,"CANCELLED",null,null,List.of()));
                        case "terminal" -> state.set(new ConversationStore.Snapshot(id,id,"COMPLETED",
                            new ConversationStore.MessageView(id,"The exhibit opens at 09:00.",Instant.EPOCH),null,
                            List.of(new SyntheticTools.Source("S1","PRIVATE","https://example.test/",null,null,null,null))));
                    }
                    return true;
                }));
                assertDoesNotThrow(()->{action.get(700,TimeUnit.MILLISECONDS);},"stalled stream blocked "+event);
                if(drain)release.countDown();
                assertTrue(closed.await(1,TimeUnit.SECONDS),"slow observer not evicted");
                worker.get(1,TimeUnit.SECONDS);
            }finally{release.countDown();}
        }
        assertEquals(drain?1:0,writes.get(),"stale output");
    }
}
