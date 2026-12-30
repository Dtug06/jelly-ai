package com.jellyai;

import com.jellyai.conversation.ConversationWorker;
import com.jellyai.gateway.ModelGateway;
import com.jellyai.gateway.ModelGateway.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3ToolIntentTest {
    static class Crash extends Error {}
    @Test void durableBeforeGet() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        var store=setup.offline();
        var json=new tools.jackson.databind.json.JsonMapper();
        var read=new ToolCall("r","web_fetch",Map.of("url",S3ReaderTest.URL));
        for(String mode:List.of("reject","cancel","crash","success")){
            var life=setup.fixture.lifecycle(setup.clock);
            var id=store.accept(OWNER,UUID.randomUUID(),"Synthetic bulletin").receipt().attemptId();
            var sends=new AtomicInteger();
            var batch=mode.equals("reject")?List.of(read,new ToolCall("bad","unknown",Map.of())):List.of(read);
            ModelGateway mock=(request,deadline,cancel)->{
                if(sends.get()>0)return new Result(Kind.COMPLETE,"ok",null,new Usage(UsageKind.KNOWN,request.units(),2));
                return new Result(Kind.TOOL_BATCH,null,null,new Usage(UsageKind.KNOWN,request.units(),
                    json.writeValueAsBytes(batch).length),batch);
            };
            var where=" WHERE i.reservation_id=(SELECT reservation_id FROM offline_chat_hold WHERE attempt_id='"+id+"')";
            try(var worker=new ConversationWorker(life,mock,Runnable::run,setup.clock::instant,fields->{
                assertEquals(1,sends.incrementAndGet());
                assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());
                try{
                    var digest=com.jellyai.context.RecallCatalog.digest("web_fetch:"+json.writeValueAsString(new TreeMap<>(fields)));
                    assertEquals(digest,scalar("SELECT i.request_digest FROM offline_tool_intent i JOIN offline_call c USING(reservation_id,ordinal,epoch,lease_token) JOIN attempt_context_binding b USING(reservation_id,lineage_digest)"+where+
                        " AND i.position=1 AND i.ordinal=1 AND i.call_id='r' AND i.tool_name='web_fetch' AND i.intent_at IS NOT NULL"));
                    assertEquals("0",scalar("SELECT count(*) FROM offline_tool_result i"+where));
                    sql("INSERT INTO offline_tool_intent SELECT * FROM offline_tool_intent i"+where+" ON CONFLICT DO NOTHING");
                }catch(Exception e){throw new AssertionError(e);}
                if(mode.equals("cancel"))life.cancel(OWNER,id);
                if(mode.equals("crash"))throw new Crash();
            })){
                if(mode.equals("crash"))assertThrows(Crash.class,worker::tick);
                else worker.tick();
            }
            setup.clock.advance(31);
            var fresh=setup.fixture.lifecycle(setup.clock);
            assertEquals(mode.equals("crash")?1:0,fresh.recover());
            assertEquals(0,fresh.recover());
            assertTrue(fresh.claim(id).isEmpty());
            assertTrue(fresh.nextQueued().isEmpty());
            assertEquals(mode.equals("reject")?0:1,sends.get());
            assertEquals(""+sends.get(),scalar("SELECT count(*) FROM offline_tool_intent i"+where));
            assertEquals(mode.equals("success")?"1":"0",scalar("SELECT count(*) FROM offline_tool_result i JOIN offline_tool_intent USING(reservation_id,ordinal,position,call_id,tool_name,request_digest,lineage_digest)"+where));
            assertEquals(switch(mode){case "cancel"->"CANCELLED";case "success"->"COMPLETED";default->"FAILED";},store.snapshot(OWNER,id).status());
            assertEquals("0",scalar("SELECT sum(reserved_units) FROM usage_day"));
        }
    }
}
