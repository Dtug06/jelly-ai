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
class S3LateObservationTest {
    @Test void continuationObservationSurvivesCancellationAndRecovery() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        var store=setup.offline();
        int total=0;
        for(boolean cancelled:new boolean[]{false,true})for(int length:new int[]{2,2001}){
            var life=setup.fixture.lifecycle(setup.clock);
            var id=store.accept(OWNER,UUID.randomUUID(),"Synthetic weather").receipt().attemptId();
            var claim=life.claim(id).orElseThrow();
            var work=life.prepareWorker(claim).orElseThrow();
            var first=work.envelope();
            var plan=new FutureTask<>(()->"plan");
            assertTrue(life.initiate(work,plan));
            var epoch=Long.parseLong(scalar("SELECT epoch FROM settings"));
            var prior=new CallProof(claim,work.reservationId(),1,epoch,RecallCatalog.digest(first.serialized()),
                first.units(),plan.get(5,TimeUnit.SECONDS).length(),UUID.randomUUID());
            var next=new com.jellyai.conversation.TimeRounds().next(life,work,prior);
            String digest=RecallCatalog.digest(next.serialized());
            var usage=new Usage(UsageKind.KNOWN,next.units(),length==2?1:length);
            var task=new FutureTask<>(()->new Result(Kind.COMPLETE,length==2?"é":"x".repeat(length),null,usage));
            assertTrue(life.initiateContinuation(work,prior,next,task));
            if(cancelled)life.cancel(OWNER,id);
            var invalid=new CallProof(claim,work.reservationId(),2,epoch,digest,next.units(),usage.outputUnits(),usage.proofId());
            assertFalse(life.finishContinuation(work,invalid,task.get(5,TimeUnit.SECONDS),1));
            life.forgetPending(work);
            setup.clock.advance(31);
            var fresh=setup.fixture.lifecycle(setup.clock);
            fresh.recover();
            assertFalse(fresh.reconcileContinuation(new CallProof(claim,work.reservationId(),2,epoch,digest,next.units(),1,UUID.randomUUID())));
            total+=first.units()+4+14000;
            assertEquals(Integer.toString(total),scalar("SELECT sum(used_units) FROM usage_day"));
            assertEquals("0",scalar("SELECT sum(reserved_units) FROM usage_day"));
            assertEquals(Integer.toString(length),scalar("SELECT observed_output FROM offline_call WHERE review_required AND ordinal=2 AND reservation_id='"+work.reservationId()+"'"));
            assertTrue(fresh.claim(id).isEmpty());
            assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
        }
    }
}
