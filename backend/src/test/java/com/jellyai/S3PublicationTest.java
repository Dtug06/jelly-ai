package com.jellyai;

import com.jellyai.conversation.*;
import com.jellyai.gateway.ModelGateway;
import com.jellyai.gateway.ModelGateway.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3PublicationTest {
    @Test void currentSourcesOnly() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        setup.clock.now=Instant.parse("2026-12-20T00:05:00Z");
        var store=setup.offline();
        var life=setup.fixture.lifecycle(setup.clock);
        var history=new Timelines(org.springframework.jdbc.core.simple.JdbcClient.create(setup.fixture.ds()));
        var json=new tools.jackson.databind.json.JsonMapper();
        var intent="Synthetic bulletin";
        String fact="The exhibit opens at 09:00.";
        var key=UUID.randomUUID();
        var id=store.accept(OWNER,key,intent).receipt().attemptId();
        var answers=List.of(fact+" [S1]","The exhibit opens at 10:00. [S1]",fact+" [X]",fact+" [S 1]",fact,fact+" [S1");
        for(int i=0;i<answers.size();i++){
            var answer=answers.get(i);
            var attempt=i==0?id:store.accept(OWNER,UUID.randomUUID(),intent).receipt().attemptId();
            assertTrue(store.snapshot(OWNER,attempt).sources().isEmpty());
            ModelGateway gateway=(request,deadline,cancel)->{
                if(!json.readTree(request.serialized()).has("toolResults")){
                    var batch=List.of(new ToolCall("r","web_fetch",Map.of("url",S3ReaderTest.URL)));
                    return new Result(Kind.TOOL_BATCH,null,null,new Usage(UsageKind.KNOWN,request.units(),
                        json.writeValueAsBytes(batch).length),batch);
                }
                return new Result(Kind.COMPLETE,answer,null,new Usage(UsageKind.KNOWN,request.units(),answer.length()));
            };
            try(var worker=new ConversationWorker(life,gateway,Runnable::run)){worker.tick();}
            var state=store.snapshot(OWNER,attempt);
            if(i>0){
                assertEquals("FAILED",state.status(),"case "+i);
                assertNull(state.message());
                assertTrue(state.sources().isEmpty());
                continue;
            }
            assertEquals("COMPLETED",state.status());
            assertEquals(1,state.sources().size());
            assertEquals(fact,state.message().text());
            var source=json.valueToTree(state.sources()).get(0);
            assertEquals("S1",source.get("sourceId").asString());
            assertEquals(S3ReaderTest.URL,source.get("url").asString());
            assertFalse(source.has("snippet")||source.has("text"));
            life.cancel(OWNER,id);
            assertEquals(state,store.snapshot(OWNER,id));
            assertEquals(state.sources(),history.history(OWNER,50,null).items().getLast().citations());
        }
        var issues=new ArrayList<String>();
        for(boolean time:List.of(false,true)){
            var trial=store.accept(OWNER,UUID.randomUUID(),"Synthetic time").receipt().attemptId();
            ModelGateway unsupported=(request,deadline,cancel)->{
                if(time&&!json.readTree(request.serialized()).has("toolResults")){
                    var batch=List.of(new ToolCall("time","get_time",Map.of()));
                    return new Result(Kind.TOOL_BATCH,null,null,new Usage(UsageKind.KNOWN,request.units(),
                        json.writeValueAsBytes(batch).length),batch);
                }
                var claim="The exhibit opens at 10:00.";
                return new Result(Kind.COMPLETE,claim,null,new Usage(UsageKind.KNOWN,request.units(),claim.length()));
            };
            try(var worker=new ConversationWorker(life,unsupported,Runnable::run)){worker.tick();}
            if(!"FAILED".equals(store.snapshot(OWNER,trial).status()))issues.add(time?"after-time":"no-tool");
        }
        var registered=scalar("SELECT metadata_digest FROM offline_source");
        for(var change:List.of("UPDATE published_source SET source_id='X'",
                "UPDATE published_source SET source_id='S1',title='Other'",
                "UPDATE published_source SET title='Bulletin';DELETE FROM offline_source")){
            sql(change);
            String version="SELECT xmin::text FROM published_source";
            var before=scalar(version);
            if(!store.snapshot(OWNER,id).sources().isEmpty())issues.add("poll");
            life.cancel(OWNER,id);
            if(!store.snapshot(OWNER,id).sources().isEmpty())issues.add("cancel");
            if(history.history(OWNER,50,null).items().stream().anyMatch(item->!item.citations().isEmpty()))issues.add("history");
            assertEquals(before,scalar(version));
        }
        assertTrue(issues.isEmpty(),issues.toString());
        sql("INSERT INTO offline_source(reservation_id,position,source_id,metadata_digest) SELECT reservation_id,1,'S1','"+
            registered+"' FROM attempt_context_binding WHERE attempt_id='"+id+"'");
        assertEquals(1,store.snapshot(OWNER,id).sources().size());
        var other=UUID.randomUUID();
        sql("INSERT INTO account VALUES ('"+other+"','other','Synthetic B','fixture-hash','ACTIVE');"+
            "INSERT INTO settings(owner) VALUES ('"+other+"');INSERT INTO timeline(id,owner) VALUES (gen_random_uuid(),'"+other+"')");
        assertEquals(404,assertThrows(ConversationFault.class,()->store.snapshot(other,id)).status());
        var cancelled=store.accept(OWNER,UUID.randomUUID(),intent).receipt().attemptId();
        life.cancel(OWNER,cancelled);
        assertEquals("CANCELLED",store.snapshot(OWNER,cancelled).status());
        assertTrue(store.snapshot(OWNER,cancelled).sources().isEmpty());
        sql("UPDATE evidence SET eligibility_revision=eligibility_revision+1 WHERE message_id IN (SELECT id FROM message WHERE content='Synthetic bulletin')");
        assertEquals(id,store.accept(OWNER,key,intent).receipt().attemptId());
        life.cancel(OWNER,id);
        assertTrue(store.snapshot(OWNER,id).sources().isEmpty());
        assertTrue(history.history(OWNER,50,null).items().stream().allMatch(item->item.citations().isEmpty()));
    }
}
