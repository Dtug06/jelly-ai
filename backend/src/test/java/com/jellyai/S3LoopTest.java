package com.jellyai;

import com.jellyai.conversation.ConversationWorker;
import com.jellyai.gateway.ModelGateway;
import com.jellyai.gateway.ModelGateway.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3LoopTest {
    @Test void twoOrderedToolsThenOnlyFinal() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        setup.clock.now=Instant.parse("2026-12-19T16:59:59Z");
        var store=setup.offline();
        var life=setup.fixture.lifecycle(setup.clock);
        var receipt=store.accept(OWNER,UUID.randomUUID(),"Synthetic local and UTC time").receipt();
        var requests=new java.util.concurrent.CopyOnWriteArrayList<String>();
        var calls=List.of(new ToolCall("local","get_time",Map.of()),
            new ToolCall("utc","get_time",Map.of("timezone","UTC")));
        var json=new tools.jackson.databind.json.JsonMapper();
        var debit=new AtomicInteger();
        ModelGateway gateway=(request,deadline,cancel)->{
            requests.add(request.serialized());
            if(requests.size()==1){
                setup.clock.advance(2);
                int bytes=json.writeValueAsBytes(calls).length+4;
                debit.addAndGet(request.units()+bytes);
                return new Result(Kind.TOOL_BATCH,"plan",null,new Usage(UsageKind.KNOWN,request.units(),bytes),calls);
            }
            debit.addAndGet(request.units()+5);
            return new Result(Kind.COMPLETE,"final",null,new Usage(UsageKind.KNOWN,request.units(),5));
        };
        try(var worker=new ConversationWorker(life,gateway,Runnable::run)){
            worker.tick();
            worker.tick();
        }
        assertEquals(2,requests.size());
        assertTrue(requests.getFirst().contains("2026-12-19T16:59:59.000Z"));
        var second=requests.getLast();
        assertTrue(second.contains("2026-12-19T17:00:01.000Z"));
        assertTrue(second.contains("2026-12-20T00:00:01"));
        assertFalse(second.contains("plan"));
        var results=json.readTree(second).get("toolResults");
        assertEquals(2,results.size());
        assertEquals("local",results.get(0).path("callId").asString(""));
        assertEquals("utc",results.get(1).path("callId").asString(""));
        for(var item:results){
            assertEquals("get_time",item.get("tool").asString());
            assertEquals("SUCCESS",item.get("status").asString());
            assertTrue(item.get("sources").isArray()&&item.get("sources").isEmpty());
            assertTrue(item.get("data").has("weekday"));
        }
        assertEquals("final",store.snapshot(OWNER,receipt.attemptId()).message().text());
        assertEquals("1",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
        assertEquals("2",scalar("SELECT count(*) FROM offline_call"));
        assertEquals("local,utc",scalar("SELECT string_agg(call_id,',' ORDER BY position) FROM offline_tool_result"));
        assertEquals(Integer.toString(debit.get()),scalar("SELECT used_units FROM usage_day"));
        assertEquals("0",scalar("SELECT reserved_units FROM usage_day"));
        var first=calls.getFirst();
        for(var batch:List.of(
                List.of(first,new ToolCall("bad","unknown",Map.of())),
                List.of(first,new ToolCall("bad","get_time",Map.of("timezone","Invalid/Zone"))),
                List.of(first,new ToolCall("bad","web_search",Map.of())),
                List.of(first,new ToolCall("local","get_time",Map.of("timezone","UTC"))),
                List.of(first,new ToolCall("repeat","get_time",Map.of("timezone","Asia/Ho_Chi_Minh"))),
                List.of(first,calls.getLast(),first,first,first))){
            var rejected=store.accept(OWNER,UUID.randomUUID(),"Synthetic invalid batch").receipt();
            var count=new AtomicInteger();
            ModelGateway invalid=(request,deadline,cancel)->{
                count.incrementAndGet();
                int bytes=json.writeValueAsBytes(batch).length+4;
                debit.addAndGet(request.units()+bytes);
                return new Result(Kind.TOOL_BATCH,"plan",null,new Usage(UsageKind.KNOWN,request.units(),bytes),batch);
            };
            try(var worker=new ConversationWorker(life,invalid,Runnable::run)){
                worker.tick();
                worker.tick();
            }
            assertEquals("FAILED",store.snapshot(OWNER,rejected.attemptId()).status());
            assertEquals(1,count.get());
            assertEquals("2",scalar("SELECT count(*) FROM offline_tool_result"));
            assertEquals("1",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
            assertEquals(Integer.toString(debit.get()),scalar("SELECT used_units FROM usage_day"));
        }
        for(String stop:List.of("cancel","lease","deadline","epoch")){
            var id=store.accept(OWNER,UUID.randomUUID(),"Synthetic "+stop).receipt().attemptId();
            var count=new AtomicInteger();
            ModelGateway interrupted=(request,deadline,cancel)->{
                count.incrementAndGet();
                switch(stop){
                    case "cancel" -> life.cancel(OWNER,id);
                    case "lease" -> setup.clock.advance(31);
                    case "deadline" -> setup.clock.advance(120);
                    case "epoch" -> {
                        try{sql("UPDATE settings SET epoch=epoch+1");}
                        catch(Exception failure){throw new AssertionError(failure);}
                    }
                }
                int bytes=json.writeValueAsBytes(calls).length+4;
                debit.addAndGet(request.units()+bytes);
                return new Result(Kind.TOOL_BATCH,"plan",null,new Usage(UsageKind.KNOWN,request.units(),bytes),calls);
            };
            try(var worker=new ConversationWorker(life,interrupted,Runnable::run)){
                worker.tick();
                worker.tick();
            }
            var state=store.snapshot(OWNER,id);
            assertEquals(1,count.get(),stop);
            if(stop.equals("cancel")||stop.equals("epoch"))assertEquals("CANCELLED",state.status());
            else assertEquals(stop.equals("lease")?"LEASE_EXPIRED":"DEADLINE_EXCEEDED",state.error().code());
            assertEquals("2",scalar("SELECT count(*) FROM offline_tool_result"));
            assertEquals("1",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
            assertEquals("0",scalar("SELECT reserved_units FROM usage_day"));
            assertEquals(Integer.toString(debit.get()),scalar("SELECT used_units FROM usage_day"),stop);
        }
    }
}
