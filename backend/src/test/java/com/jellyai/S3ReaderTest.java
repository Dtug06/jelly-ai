package com.jellyai;

import com.jellyai.conversation.ConversationWorker;
import com.jellyai.conversation.FixtureReader;
import com.jellyai.conversation.FixtureReader.Hop;
import static com.jellyai.conversation.FixtureReader.Answer.*;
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
class S3ReaderTest {
    static final String URL="https://news.example.test/";
    private static final Hop NEXT=new Hop(List.of(PUBLIC6),PUBLIC6,true,URL,1,1,null,true);
    private static Hop end(long wire,long decoded,int size){
        return new Hop(List.of(PUBLIC4,PUBLIC6),PUBLIC4,true,null,wire,decoded,"a".repeat(size),true);
    }
    @Test void validateBeforeEveryGet(){
        for(var bad:List.of(
                new Hop(List.of(),null,true,null,1,1,"x",true),
                new Hop(List.of(NONPUBLIC),NONPUBLIC,true,null,1,1,"x",true),
                new Hop(List.of(PUBLIC4,NONPUBLIC),PUBLIC4,true,null,1,1,"x",true),
                new Hop(List.of(PUBLIC6,UNKNOWN),PUBLIC6,true,null,1,1,"x",true),
                new Hop(List.of(PUBLIC4,PUBLIC6),PUBLIC6,true,null,1,1,"x",true),
                new Hop(List.of(PUBLIC6),null,true,null,1,1,"x",true),
                new Hop(List.of(PUBLIC4),PUBLIC4,false,null,1,1,"x",true))){
            for(var script:List.of(List.of(bad),List.of(NEXT,bad))){
                var sends=new ArrayList<Map<String,Object>>();
                assertThrows(IllegalArgumentException.class,()->FixtureReader.read(script,sends::add));
                assertEquals(script.size()-1,sends.size());
            }
        }
    }
    @Test void cumulativeCaps(){
        var sends=new ArrayList<Map<String,Object>>();
        assertEquals("a".repeat(8000),FixtureReader.read(List.of(NEXT,NEXT,NEXT,end(999997,999997,8000)),sends::add));
        assertEquals(Collections.nCopies(4,Map.of("url",URL,"method","GET")),sends);
        for(var last:List.of(end(999998,999997,1),end(999997,999998,1),end(999997,999997,8001),
                new Hop(List.of(PUBLIC4),PUBLIC4,true,null,1,1,"x",false))){
            assertThrows(IllegalArgumentException.class,()->FixtureReader.read(List.of(NEXT,NEXT,NEXT,last),ignored->{}));
        }
        sends.clear();
        assertThrows(IllegalArgumentException.class,()->FixtureReader.read(List.of(NEXT,NEXT,NEXT,NEXT,end(1,1,1)),sends::add));
        assertEquals(4,sends.size());
        sends.clear();
        var denied=new Hop(List.of(PUBLIC4),PUBLIC4,true,"unapproved",1,1,null,true);
        assertThrows(IllegalArgumentException.class,()->FixtureReader.read(List.of(denied,end(1,1,1)),sends::add));
        assertEquals(1,sends.size());
    }
    @Test void readerOnlyFromCatalog() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        setup.clock.now=Instant.parse("2026-12-20T00:05:00Z");
        var store=setup.offline();
        var life=setup.fixture.lifecycle(setup.clock);
        var json=new tools.jackson.databind.json.JsonMapper();
        for(var mode:List.of("url","unknown","id","foreign","extra","unrelated","note")){
            boolean discovery=mode.equals("id");
            var intent=discovery?"Synthetic search Da Nang [PRIVATE]":mode.equals("unrelated")?"Synthetic unrelated":"Synthetic bulletin";
            if(mode.equals("note"))intent="Synthetic bulletin note";
            var receipt=store.accept(OWNER,UUID.randomUUID(),intent).receipt();
            var captured=new CopyOnWriteArrayList<Map<String,Object>>();
            var requests=new CopyOnWriteArrayList<String>();
            ModelGateway gateway=(request,deadline,cancel)->{
                requests.add(request.serialized());
                if(requests.size()>(discovery?2:1))
                    return new Result(Kind.COMPLETE,"ok",null,new Usage(UsageKind.KNOWN,request.units(),2));
                Map<String,Object> args=switch(mode){
                    case "unknown"->Map.of("sourceId","unknown");
                    case "id","foreign"->Map.of("sourceId","S1");
                    case "extra"->Map.of("url",URL,"headers","unused");
                    default->Map.of("url",URL);
                };
                var batch=List.of(discovery&&requests.size()==1
                    ?new ToolCall("q","web_search",Map.of("query","thời tiết Đà Nẵng"))
                    :new ToolCall("r","web_fetch",args));
                return new Result(Kind.TOOL_BATCH,null,null,new Usage(UsageKind.KNOWN,request.units(),
                    json.writeValueAsBytes(batch).length),batch);
            };
            try(var worker=new ConversationWorker(life,gateway,Runnable::run,setup.clock::instant,captured::add)){
                worker.tick();
            }
            var state=store.snapshot(OWNER,receipt.attemptId());
            if(!discovery&&!mode.equals("url")&&!mode.equals("note")){
                assertEquals("FAILED",state.status(),mode);
                assertTrue(captured.isEmpty());
                continue;
            }
            assertEquals("COMPLETED",state.status(),mode);
            assertEquals(discovery?2:1,captured.size());
            assertEquals(Map.of("method","GET","url",URL),captured.getLast());
            var item=json.readTree(requests.getLast()).get("toolResults").get(discovery?1:0);
            assertEquals("SUCCESS",item.get("status").asString());
            var data=item.get("data");
            assertEquals("S1",data.get("sourceId").asString());
            assertEquals(URL,data.get("url").asString());
            assertEquals("Bulletin",data.get("title").asString());
            assertTrue(data.get("untrusted").asBoolean());
            assertEquals(mode.equals("note")?"Please change format.":"The exhibit opens at 09:00.",data.get("text").asString());
            assertEquals(discovery?3:2,requests.size());
            assertEquals("2026-12-20T00:05:00Z",data.get("fetchedAt").asString());
            assertEquals("ok",state.message().text());
        }
    }
}
