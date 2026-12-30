package com.jellyai;

import com.jellyai.conversation.ConversationWorker;
import com.jellyai.conversation.AttemptLifecycle.CallProof;
import com.jellyai.conversation.AttemptLifecycle.Claim;
import com.jellyai.gateway.ModelGateway;
import com.jellyai.gateway.ModelGateway.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3LoopOutcomeTest {
    @Test void rejectInvalidResultsAndAccountForLateFinal() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        var store=setup.offline();
        var life=setup.fixture.lifecycle(setup.clock);
        var calls=List.of(new ToolCall("local","get_time",Map.of()));
        int batch=new tools.jackson.databind.json.JsonMapper().writeValueAsBytes(calls).length;
        assertAll(List.of("cancel","oversize","mixed-first","mixed-second","oversize-plan").stream().map(mode->()->{
            var id=store.accept(OWNER,UUID.randomUUID(),"Synthetic "+mode).receipt().attemptId();
            var rounds=new AtomicInteger();
            var expected=new AtomicInteger();
            ModelGateway gateway=(request,deadline,cancel)->{
                int round=rounds.incrementAndGet();
                if(round==1&&!mode.equals("mixed-first")){
                    expected.addAndGet(request.units()+batch);
                    return new Result(Kind.TOOL_BATCH,null,null,new Usage(UsageKind.KNOWN,request.units(),batch),calls);
                }
                if(mode.equals("cancel")){
                    life.cancel(OWNER,id);
                    expected.addAndGet(request.units()+2);
                    return new Result(Kind.COMPLETE,"ok",null,new Usage(UsageKind.KNOWN,request.units(),2));
                }
                expected.addAndGet(14000);
                String text=mode.startsWith("mixed")?"plan":"x".repeat(2001);
                return new Result(mode.equals("oversize-plan")?Kind.TOOL_BATCH:Kind.COMPLETE,text,null,
                    new Usage(UsageKind.KNOWN,request.units(),text.length()),mode.equals("oversize")?List.of():calls);
            };
            try(var worker=new ConversationWorker(life,gateway,Runnable::run)){
                worker.tick();
                var state=store.snapshot(OWNER,id);
                assertEquals(mode.equals("cancel")?"CANCELLED":"FAILED",state.status(),mode);
                assertNull(state.message());
                String reservation=scalar("SELECT reservation_id FROM offline_chat_hold WHERE attempt_id='"+id+"'");
                assertEquals(Integer.toString(expected.get()),scalar("SELECT settled_units FROM offline_chat_hold WHERE attempt_id='"+id+"'"),mode);
                if(!mode.equals("cancel")){
                    int measured=mode.startsWith("mixed")?4+batch:2001+(mode.equals("oversize-plan")?batch:0);
                    assertEquals(Integer.toString(measured),scalar("SELECT observed_output FROM offline_call WHERE reservation_id='"+reservation+"' ORDER BY ordinal DESC LIMIT 1"),mode);
                    if(mode.equals("oversize-plan")){
                        String where=" FROM offline_call WHERE reservation_id='"+reservation+"' AND ordinal=2";
                        var claim=new Claim(OWNER,id,UUID.fromString(scalar("SELECT lease_token"+where)));
                        var conflicting=new CallProof(claim,UUID.fromString(reservation),2,
                            Long.parseLong(scalar("SELECT epoch"+where)),scalar("SELECT request_digest"+where),
                            Integer.parseInt(scalar("SELECT input_bytes"+where)),1,UUID.randomUUID());
                        assertFalse(setup.fixture.lifecycle(setup.clock).reconcileContinuation(conflicting));
                        assertEquals("t",scalar("SELECT review_required"+where));
                        assertEquals(Integer.toString(expected.get()),scalar("SELECT settled_units FROM offline_chat_hold WHERE attempt_id='"+id+"'"));
                    }
                }
                assertEquals(mode.equals("mixed-first")?1:2,rounds.get());
            }finally{life.cancel(OWNER,id);}
        }));
    }
}
