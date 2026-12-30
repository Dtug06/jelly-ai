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
class S3AggregateTest {
    @Test void distinctCallsAcrossBatchesAndWeatherPublication() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        setup.clock.now=Instant.parse("2026-12-20T00:05:00Z");
        var store=setup.offline();
        var life=setup.fixture.lifecycle(setup.clock);
        var json=new tools.jackson.databind.json.JsonMapper();
        var first=List.of(new ToolCall("a","get_time",Map.of("timezone","Asia/Ho_Chi_Minh")),
                          new ToolCall("b","get_time",Map.of("timezone","UTC")));
        var second=List.of(new ToolCall("c","get_time",Map.of("timezone","Asia/Tokyo")),
                           new ToolCall("d","get_weather",Map.of("location","Da Nang")),
                           new ToolCall("e","get_time",Map.of("timezone","Europe/Paris")));
        for(int total:List.of(4,5)){
            var attempt=store.accept(OWNER,UUID.randomUUID(),"Synthetic weather Da Nang").receipt().attemptId();
            var rounds=new AtomicInteger();
            var local=new AtomicInteger();
            var weather=new AtomicInteger();
            ModelGateway gateway=(request,deadline,cancel)->{
                int round=rounds.incrementAndGet();
                if(round==3){
                    var results=json.readTree(request.serialized()).get("toolResults");
                    assertEquals(4,results.size());
                    for(int i=0;i<4;i++)assertEquals("abcd".substring(i,i+1),results.get(i).get("callId").asString());
                    var text="24 °C [WX1]";
                    return new Result(Kind.COMPLETE,text,null,new Usage(UsageKind.KNOWN,request.units(),
                        text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length));
                }
                var calls=round==1?first:second.subList(0,total-2);
                return new Result(Kind.TOOL_BATCH,null,null,new Usage(UsageKind.KNOWN,request.units(),
                    json.writeValueAsBytes(calls).length),calls);
            };
            try(var worker=new ConversationWorker(life,gateway,Runnable::run,()->{
                local.incrementAndGet();
                return setup.clock.instant();
            },ignored->weather.incrementAndGet())){worker.tick();}
            var state=store.snapshot(OWNER,attempt);
            assertEquals(total==4?3:2,rounds.get());
            assertEquals(total==4?3:2,local.get());
            assertEquals(total==4?1:0,weather.get());
            assertEquals(total==4?"COMPLETED":"FAILED",state.status());
            assertEquals(total==4?1:0,state.sources().size());
            assertEquals("0",scalar("SELECT sum(reserved_units) FROM usage_day"));
            if(total==4){
                assertEquals("24 °C",state.message().text());
                var wx=json.valueToTree(state.sources()).get(0);
                assertEquals("WX1",wx.get("sourceId").asString());
                assertEquals("°C",wx.get("unit").asString());
                assertEquals("2026-12-20T01:00:00Z",wx.get("validUntil").asString());
            }else assertNull(state.message());
        }
    }
}
