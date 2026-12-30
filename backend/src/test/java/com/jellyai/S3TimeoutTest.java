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
class S3TimeoutTest {
    @Test void toolCannotOutliveItsBudget() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        var store=setup.offline();
        var life=setup.fixture.lifecycle(setup.clock);
        var calls=List.of(new ToolCall("local","get_time",Map.of()),
            new ToolCall("utc","get_time",Map.of("timezone","UTC")));
        int bytes=new tools.jackson.databind.json.JsonMapper().writeValueAsBytes(calls).length;
        for(int remaining:new int[]{120,4}){
            var receipt=store.accept(OWNER,UUID.randomUUID(),"Synthetic timeout").receipt();
            setup.clock.advance(120-remaining);
            var models=new AtomicInteger();
            var tools=new AtomicInteger();
            var observed=new AtomicInteger();
            ModelGateway gateway=(request,deadline,cancel)->{
                if(models.incrementAndGet()>1)return new Result(Kind.COMPLETE,"bad",null,Usage.unknown());
                return new Result(Kind.TOOL_BATCH,null,null,new Usage(UsageKind.KNOWN,request.units(),bytes),calls);
            };
            try(var worker=new ConversationWorker(life,gateway,Runnable::run,()->{
                tools.incrementAndGet();
                try{
                    if("t".equals(scalar("SELECT to_regclass('offline_tool_intent') IS NOT NULL")))
                        observed.set(Integer.parseInt(scalar("SELECT count(*) FROM offline_tool_intent i JOIN offline_chat_hold h USING(reservation_id) WHERE h.attempt_id='"+receipt.attemptId()+"' AND i.position=1 AND i.call_id='local' AND i.tool_name='get_time'")));
                }catch(Exception e){throw new AssertionError(e);}
                setup.clock.advance(Math.min(remaining,10));
                return setup.clock.instant();
            })){
                worker.tick();
                worker.tick();
            }
            assertEquals(1,tools.get());
            assertEquals(1,observed.get(),"committed intent visible from independent connection inside tool");
            assertEquals(1,models.get());
            var state=store.snapshot(OWNER,receipt.attemptId());
            assertEquals("FAILED",state.status());
            assertEquals("DEADLINE_EXCEEDED",state.error().code());
            assertEquals("0",scalar("SELECT count(*) FROM offline_tool_result"));
            assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
            assertEquals("0",scalar("SELECT sum(reserved_units) FROM usage_day"));
        }
    }
}
