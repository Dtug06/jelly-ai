package com.jellyai;

import com.jellyai.context.RecallCatalog;
import com.jellyai.context.SyntheticContext.Envelope;
import com.jellyai.conversation.AttemptLifecycle.CallProof;
import com.jellyai.gateway.ModelGateway.*;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3RoundTest {
    @Test void fourCallsOnePublication() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        var store=setup.offline();
        var life=setup.fixture.lifecycle(setup.clock);
        var receipt=store.accept(OWNER,UUID.randomUUID(),"Synthetic weather").receipt();
        var claim=life.claim(receipt.attemptId()).orElseThrow();
        var work=life.prepareWorker(claim).orElseThrow();
        var request=work.envelope();
        long epoch=Long.parseLong(scalar("SELECT epoch FROM attempt"));
        int expected=0;
        FutureTask<String> task=new FutureTask<>(()->"plan");
        assertTrue(life.initiate(work,task));
        var rounds=new com.jellyai.conversation.TimeRounds();
        for(int ordinal=1;ordinal<=4;ordinal++){
            var text=task.get(5,TimeUnit.SECONDS);
            int bytes=text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            expected+=request.units()+bytes;
            var proof=new CallProof(claim,work.reservationId(),ordinal,epoch,
                RecallCatalog.digest(request.serialized()),request.units(),bytes,UUID.randomUUID());
            var next=ordinal==4?request:rounds.next(life,work,proof);
            assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
            if(ordinal==4){
                assertFalse(life.initiateContinuation(work,proof,next,new FutureTask<>(()->"unexpected")));
                var reused=UUID.fromString(scalar("SELECT proof_id FROM offline_call WHERE ordinal=1"));
                var mismatch=new Result(Kind.COMPLETE,text,null,new Usage(UsageKind.KNOWN,request.units(),bytes,reused));
                assertFalse(life.finishContinuation(work,proof,mismatch,1));
                assertEquals("1",scalar("SELECT count(*) FROM offline_call WHERE ordinal=4 AND review_required AND proof_id IS NULL"));
                assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
                var result=new Result(Kind.COMPLETE,text,null,new Usage(UsageKind.KNOWN,request.units(),bytes,proof.id()));
                assertTrue(life.finishContinuation(work,proof,result,1));
                assertFalse(life.finishContinuation(work,proof,result,1));
                assertEquals(text,store.snapshot(OWNER,receipt.attemptId()).message().text());
            }else{
                var tooLarge=new Envelope("x".repeat(12001),12001,request.identityVersion(),request.identityHash());
                assertFalse(life.initiateContinuation(work,proof,tooLarge,new FutureTask<>(()->"unexpected")));
                assertEquals(Integer.toString(ordinal),scalar("SELECT count(*) FROM offline_call"));
                boolean last=ordinal==3;
                task=new FutureTask<>(()->last?"é".repeat(1000):"plan");
                assertTrue(life.initiateContinuation(work,proof,next,task));
                request=next;
            }
        }
        assertEquals("1",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
        assertEquals("4",scalar("SELECT count(*) FROM offline_call WHERE proof_id IS NOT NULL"));
        assertEquals(Integer.toString(expected),scalar("SELECT used_units FROM usage_day"));
        assertEquals("0",scalar("SELECT reserved_units FROM usage_day"));

        var second=store.accept(OWNER,UUID.randomUUID(),"Synthetic oversized response").receipt();
        var oversized=life.prepareWorker(life.claim(second.attemptId()).orElseThrow()).orElseThrow();
        var response=new FutureTask<>(()->new Result(Kind.COMPLETE,"é".repeat(1000)+"x",null,
            new Usage(UsageKind.KNOWN,oversized.envelope().units(),2001)));
        assertTrue(life.initiate(oversized,response));
        assertFalse(life.finish(oversized,response.get(5,TimeUnit.SECONDS),1));
        var failed=store.snapshot(OWNER,second.attemptId());
        assertEquals("FAILED",failed.status());
        assertEquals("BUDGET_EXCEEDED",failed.error().code());
        assertEquals("1",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
        assertEquals("0",scalar("SELECT reserved_units FROM usage_day"));
        assertEquals(Integer.toString(expected+14000),scalar("SELECT used_units FROM usage_day"));
        assertEquals("1",scalar("SELECT count(*) FROM offline_call WHERE review_required AND observed_output=2001"));
        assertEquals("2",scalar("SELECT count(*) FROM offline_call WHERE review_required"));
    }
}
