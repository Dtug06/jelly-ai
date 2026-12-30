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
class S3BatchIdTest {
    @Test void rejectInvalidSecondIdBeforeEitherTool() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        var store=setup.offline();
        var life=setup.fixture.lifecycle(setup.clock);
        var json=new tools.jackson.databind.json.JsonMapper();
        for(char invalid:new char[]{0,Character.MIN_HIGH_SURROGATE,Character.MIN_LOW_SURROGATE}){
            var receipt=store.accept(OWNER,UUID.randomUUID(),"Synthetic time").receipt();
            var calls=List.of(new ToolCall("local","get_time",Map.of()),
                new ToolCall("utc"+invalid,"get_time",Map.of("timezone","UTC")));
            int bytes=json.writeValueAsString(calls).getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            var tools=new AtomicInteger();
            var models=new AtomicInteger();
            ModelGateway gateway=(request,deadline,cancel)->{
                models.incrementAndGet();
                return new Result(Kind.TOOL_BATCH,null,null,new Usage(UsageKind.KNOWN,request.units(),bytes),calls);
            };
            try(var worker=new ConversationWorker(life,gateway,Runnable::run,()->{
                tools.incrementAndGet();
                return setup.clock.instant();
            })){
                try{worker.tick();}finally{assertEquals(0,tools.get());}
                worker.tick();
            }
            assertEquals(1,models.get());
            assertEquals("FAILED",store.snapshot(OWNER,receipt.attemptId()).status());
            assertEquals("0",scalar("SELECT count(*) FROM offline_tool_result"));
            assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
            assertEquals("0",scalar("SELECT sum(reserved_units) FROM usage_day"));
            assertEquals("0",scalar("SELECT count(*) FROM offline_chat_hold WHERE settled_units IS NULL"));
        }
    }
}
