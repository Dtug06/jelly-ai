package com.jellyai;

import com.jellyai.conversation.ConversationWorker;
import com.jellyai.gateway.ModelGateway;
import com.jellyai.gateway.ModelGateway.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3ToolsTest {
    @Test void approvedProjectionOnly() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        sql("UPDATE settings SET area_ref='Hanoi'");
        var setup=new S3AdmissionTest();
        setup.clock.now=Instant.parse("2026-12-20T00:05:00Z");
        var store=setup.offline();
        var life=setup.fixture.lifecycle(setup.clock);
        var json=new tools.jackson.databind.json.JsonMapper();
        var date="2026-12-20";
        var captured=new CopyOnWriteArrayList<Map<String,Object>>();
        var phrase="thời tiết Đà Nẵng";
        for(String mode:List.of("explicit","default","missing","search","denied")){
            boolean search=mode.equals("search")||mode.equals("denied");
            if(mode.equals("missing"))sql("UPDATE settings SET area_ref=NULL");
            var intent=switch(mode){
                case "explicit"->"Synthetic weather Da Nang";
                case "search"->"Synthetic search Da Nang [PRIVATE]";
                case "denied"->"Synthetic unrelated [PRIVATE]";
                default->"Synthetic weather";
            };
            var receipt=store.accept(OWNER,UUID.randomUUID(),intent).receipt();
            var call=search?new ToolCall("q","web_search",Map.of("query",phrase)):
                new ToolCall("w","get_weather",mode.equals("explicit")?Map.of("location","Da Nang"):Map.of());
            var requests=new CopyOnWriteArrayList<String>();
            captured.clear();
            ModelGateway gateway=(request,deadline,cancel)->{
                requests.add(request.serialized());
                if(requests.size()==1)return new Result(Kind.TOOL_BATCH,null,null,
                    new Usage(UsageKind.KNOWN,request.units(),json.writeValueAsBytes(List.of(call)).length),List.of(call));
                return new Result(Kind.COMPLETE,"ok",null,new Usage(UsageKind.KNOWN,request.units(),2));
            };
            try(var worker=new ConversationWorker(life,gateway,Runnable::run,setup.clock::instant,captured::add)){
                worker.tick();
            }
            var state=store.snapshot(OWNER,receipt.attemptId());
            if(mode.equals("denied")){
                assertEquals("FAILED",state.status());
                assertTrue(captured.isEmpty());
                assertEquals(1,requests.size());
                continue;
            }
            assertEquals("COMPLETED",state.status(),mode);
            assertEquals(2,requests.size());
            var envelope=json.readTree(requests.getLast()).get("toolResults").get(0);
            assertEquals(call.id(),envelope.path("callId").asString(""));
            assertEquals(call.name(),envelope.path("tool").asString(""));
            assertTrue(envelope.path("sources").isArray());
            assertEquals(mode.equals("missing")?0:1,envelope.get("sources").size());
            assertEquals(mode.equals("missing")?"ERROR":"SUCCESS",envelope.path("status").asString(""));
            var result=envelope.get("data");
            if(!mode.equals("missing")){
                assertEquals(search?"S1":"WX1",envelope.get("sources").get(0).get("sourceId").asString());
                assertEquals(search?"2026-12-20T00:05:00Z":"2026-12-20T00:00:00Z",envelope.get("fetchedAt").asString());
            }
            if(mode.equals("missing")){
                assertEquals("LOCATION_REQUIRED",envelope.get("error").get("code").asString());
                assertFalse(envelope.get("error").get("retryable").asBoolean());
                assertTrue(captured.isEmpty());
            }else if(search){
                assertEquals(List.of(Map.of("query",phrase,"language","vi","freshnessDays",1,"maxResults",1)),captured);
                assertEquals("S1",result.get("sourceId").asString());
                assertEquals("Bulletin",result.get("title").asString());
            }else{
                boolean explicit=mode.equals("explicit");
                assertEquals(List.of(Map.of("latitude",explicit?16.05:21.03,"longitude",explicit?108.20:105.85,
                    "startDate",date,"endDate",date)),captured);
                assertEquals(24,result.get("temperature").asInt());
                assertEquals("°C",result.get("unit").asString());
                assertEquals("WX1",result.get("sourceId").asString());
                assertEquals("2026-12-20T00:00:00Z",result.get("observedAt").asString());
                assertEquals("2026-12-20T01:00:00Z",result.get("validUntil").asString());
            }
        }
        assertEquals("3",scalar("SELECT count(*) FROM offline_source"));
        assertEquals("6",scalar("SELECT count(*) FROM evidence"));
        assertEquals("0",scalar("SELECT count(*) FROM evidence e JOIN message m ON m.id=e.message_id WHERE m.role<>'USER'"));
        for(int count:new int[]{0,5,6}){
            var receipt=store.accept(OWNER,UUID.randomUUID(),"Synthetic search Da Nang [PRIVATE]").receipt();
            var calls=List.of(new ToolCall("a","web_search",Map.of("query",phrase,"maxResults",5)),
                new ToolCall("b","web_search",Map.of("query",phrase,"maxResults",count)));
            var batch=count==5?calls.subList(0,1):calls;
            captured.clear();
            ModelGateway gateway=(request,deadline,cancel)->{
                if(!captured.isEmpty())return new Result(Kind.COMPLETE,"ok",null,new Usage(UsageKind.KNOWN,request.units(),2));
                return new Result(Kind.TOOL_BATCH,null,null,new Usage(UsageKind.KNOWN,request.units(),
                    json.writeValueAsBytes(batch).length),batch);
            };
            try(var worker=new ConversationWorker(life,gateway,Runnable::run,setup.clock::instant,captured::add)){
                worker.tick();
            }
            assertEquals(count==5?"COMPLETED":"FAILED",store.snapshot(OWNER,receipt.attemptId()).status());
            assertEquals(count==5?List.of(Map.of("query",phrase,"language","vi","freshnessDays",1,"maxResults",5)):List.of(),captured);
        }
        var moved=store.accept(OWNER,UUID.randomUUID(),"Synthetic search Da Nang [PRIVATE]").receipt();
        captured.clear();
        ModelGateway misbound=(request,deadline,cancel)->{
            if(captured.isEmpty()){
                var batch=List.of(new ToolCall("t","get_time",Map.of()),new ToolCall("s","web_search",Map.of("query",phrase)));
                return new Result(Kind.TOOL_BATCH,null,null,new Usage(UsageKind.KNOWN,request.units(),
                    json.writeValueAsBytes(batch).length),batch);
            }
            try{sql("UPDATE offline_source SET position=1 WHERE position=2");}
            catch(Exception failure){throw new AssertionError(failure);}
            return new Result(Kind.COMPLETE,"ok",null,new Usage(UsageKind.KNOWN,request.units(),2));
        };
        try(var worker=new ConversationWorker(life,misbound,Runnable::run,setup.clock::instant,captured::add)){
            worker.tick();
        }
        assertEquals(1,captured.size());
        assertEquals("1",scalar("SELECT count(*) FROM offline_source s JOIN offline_tool_result t USING(reservation_id,position) WHERE t.tool_name='get_time'"));
        assertNotEquals("COMPLETED",store.snapshot(OWNER,moved.attemptId()).status());
        setup.clock.now=Instant.parse("2026-12-20T00:59:59Z");
        var expired=store.accept(OWNER,UUID.randomUUID(),"Synthetic weather Da Nang").receipt();
        captured.clear();
        ModelGateway aging=(request,deadline,cancel)->{
            if(captured.isEmpty()){
                var batch=List.of(new ToolCall("wx","get_weather",Map.of("location","Da Nang")));
                return new Result(Kind.TOOL_BATCH,null,null,new Usage(UsageKind.KNOWN,request.units(),
                    json.writeValueAsBytes(batch).length),batch);
            }
            setup.clock.advance(1);
            return new Result(Kind.COMPLETE,"ok",null,new Usage(UsageKind.KNOWN,request.units(),2));
        };
        try(var worker=new ConversationWorker(life,aging,Runnable::run,setup.clock::instant,captured::add)){
            worker.tick();
        }
        assertEquals(1,captured.size());
        assertNotEquals("COMPLETED",store.snapshot(OWNER,expired.attemptId()).status());
        assertNull(store.snapshot(OWNER,expired.attemptId()).message());
    }
}
