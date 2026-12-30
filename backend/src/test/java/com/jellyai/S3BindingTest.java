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
class S3BindingTest {
    @Test void changedToolResultPreventsPublication() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        var store=setup.offline();
        var life=setup.fixture.lifecycle(setup.clock);
        var receipt=store.accept(OWNER,UUID.randomUUID(),"Synthetic local and UTC time").receipt();
        var rounds=new AtomicInteger();
        var calls=List.of(new ToolCall("first","get_time",Map.of()),
            new ToolCall("second","get_time",Map.of("timezone","UTC")));
        ModelGateway gateway=(request,deadline,cancel)->{
            if(rounds.incrementAndGet()==1){
                int bytes=new tools.jackson.databind.json.JsonMapper().writeValueAsBytes(calls).length;
                return new Result(Kind.TOOL_BATCH,null,null,new Usage(UsageKind.KNOWN,request.units(),bytes),calls);
            }
            try{sql("UPDATE offline_tool_result SET result_digest=repeat('0',64) WHERE position=1");}
            catch(Exception failed){throw new AssertionError(failed);}
            return new Result(Kind.COMPLETE,"final",null,new Usage(UsageKind.KNOWN,request.units(),5));
        };
        try(var worker=new ConversationWorker(life,gateway,Runnable::run)){
            worker.tick();
            worker.tick();
        }
        assertEquals(2,rounds.get());
        assertEquals("CANCELLED",store.snapshot(OWNER,receipt.attemptId()).status());
        assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
        assertEquals("0",scalar("SELECT reserved_units FROM usage_day"));
        assertEquals("first,second",scalar("SELECT array_to_string(call_ids,',') FROM offline_round WHERE ordinal=2"));
        assertEquals("1",scalar("SELECT count(*) FROM attempt_context_binding"));
    }
}
