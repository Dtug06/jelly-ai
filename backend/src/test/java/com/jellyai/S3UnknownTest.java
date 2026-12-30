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
class S3UnknownTest {
    @Test void unknownFinalUsageHasIndependentCeiling() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        var store=setup.offline();
        var life=setup.fixture.lifecycle(setup.clock);
        var receipt=store.accept(OWNER,UUID.randomUUID(),"Synthetic weather").receipt();
        var claim=life.claim(receipt.attemptId()).orElseThrow();
        var work=life.prepareWorker(claim).orElseThrow();
        var first=work.envelope();
        long epoch=Long.parseLong(scalar("SELECT epoch FROM attempt"));
        var plan=new FutureTask<>(()->"plan");
        assertTrue(life.initiate(work,plan));
        int output=plan.get(5,TimeUnit.SECONDS).length();
        int initial=first.units()+output;
        var prior=new CallProof(claim,work.reservationId(),1,epoch,RecallCatalog.digest(first.serialized()),
            first.units(),output,UUID.randomUUID());
        var next=new com.jellyai.conversation.TimeRounds().next(life,work,prior);
        var task=new FutureTask<>(()->new Result(Kind.COMPLETE,"é",null,Usage.unknown()));
        assertTrue(life.initiateContinuation(work,prior,next,task));
        String digest=RecallCatalog.digest(next.serialized());
        var pending=new CallProof(claim,work.reservationId(),2,epoch,digest,next.units(),2,null);
        assertTrue(life.finishContinuation(work,pending,task.get(5,TimeUnit.SECONDS),1));
        var snapshot=store.snapshot(OWNER,receipt.attemptId());
        assertEquals("é",snapshot.message().text());
        assertEquals(Integer.toString(initial+14000),scalar("SELECT used_units FROM usage_day"));
        assertEquals("0",scalar("SELECT reserved_units FROM usage_day"));
        var again=setup.fixture.lifecycle(setup.clock);
        assertFalse(again.reconcileContinuation(new CallProof(claim,work.reservationId(),2,epoch,digest,next.units(),1,UUID.randomUUID())));
        assertEquals(Integer.toString(initial+14000),scalar("SELECT used_units FROM usage_day"));
        var verified=new CallProof(claim,work.reservationId(),2,epoch,digest,next.units(),2,UUID.randomUUID());
        assertTrue(again.reconcileContinuation(verified));
        assertFalse(again.reconcileContinuation(verified));
        assertEquals(Integer.toString(initial+next.units()+2),scalar("SELECT used_units FROM usage_day"));
        assertEquals(snapshot,store.snapshot(OWNER,receipt.attemptId()));
    }
}
