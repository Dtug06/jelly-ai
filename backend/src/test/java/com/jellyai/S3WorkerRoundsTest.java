package com.jellyai;

import com.jellyai.conversation.ConversationWorker;
import com.jellyai.gateway.ModelGateway;
import com.jellyai.gateway.ModelGateway.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3WorkerRoundsTest {
    @Test void exactContinuationCapThenOneOver() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        var store=setup.offline();
        var life=setup.fixture.lifecycle(setup.clock);
        var json=new tools.jackson.databind.json.JsonMapper();
        var zones=List.of("Asia/Ho_Chi_Minh","UTC","Asia/Tokyo");
        int base=0;
        for(int target:new int[]{0,12000,12001}){
            int padding=target==0?0:target-base;
            var receipt=store.accept(OWNER,UUID.randomUUID(),"Synthetic time"+"é".repeat(padding/2)+"x".repeat(padding%2)).receipt();
            var sizes=new CopyOnWriteArrayList<Integer>();
            ModelGateway gateway=(request,deadline,cancel)->{
                int round=sizes.size();
                sizes.add(request.units());
                if(round==3)return new Result(Kind.COMPLETE,"é".repeat(1000),null,new Usage(UsageKind.KNOWN,request.units(),2000));
                var calls=List.of(new ToolCall("time"+round,"get_time",Map.of("timezone",zones.get(round))));
                return new Result(Kind.TOOL_BATCH,"plan",null,new Usage(UsageKind.KNOWN,request.units(),
                    4+json.writeValueAsBytes(calls).length),calls);
            };
            try(var worker=new ConversationWorker(life,gateway,Runnable::run)){
                worker.tick();
                worker.tick();
            }
            var snapshot=store.snapshot(OWNER,receipt.attemptId());
            if(target==12001){
                assertEquals(3,sizes.size());
                assertEquals("FAILED",snapshot.status());
                assertEquals("BUDGET_EXCEEDED",snapshot.error().code());
                assertNull(snapshot.message());
            }else{
                assertEquals(4,sizes.size());
                if(target==0)base=sizes.getLast();
                else assertEquals(target,sizes.getLast());
                assertEquals("COMPLETED",snapshot.status());
                assertEquals("é".repeat(1000),snapshot.message().text());
            }
            assertEquals("0",scalar("SELECT sum(reserved_units) FROM usage_day"));
        }
        assertEquals("2",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
        assertEquals("2",scalar("SELECT count(*) FROM offline_round WHERE ordinal=4 AND call_ids=ARRAY['time0','time1','time2']"));
    }
}
