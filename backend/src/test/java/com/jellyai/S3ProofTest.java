package com.jellyai;

import com.jellyai.context.SyntheticContext.Envelope;
import com.jellyai.conversation.AttemptLifecycle.Dispatch;
import com.jellyai.gateway.ModelGateway.*;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3ProofTest {
    @Test void lateProofMustMatchCommittedEnvelope() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup = new S3AdmissionTest();
        var store = setup.offline();
        var life = setup.fixture.lifecycle(setup.clock);
        var receipt = store.accept(OWNER,UUID.randomUUID(),"Synthetic weather").receipt();
        var claim = life.claim(receipt.attemptId()).orElseThrow();
        var work = life.prepareWorker(claim).orElseThrow();
        var e = work.envelope();
        var call = new FutureTask<>(()->new Result(Kind.COMPLETE,"ok",null,new Usage(UsageKind.KNOWN,e.units(),2)));
        assertTrue(life.initiate(work,call));
        var result = call.get(5,java.util.concurrent.TimeUnit.SECONDS);
        life.forgetPending(work);
        var restarted = setup.fixture.lifecycle(setup.clock);
        restarted.rejectDispatch(work);
        assertEquals("RUNNING",store.snapshot(OWNER,receipt.attemptId()).status());
        restarted.cancel(OWNER,receipt.attemptId());
        assertEquals("14000",scalar("SELECT used_units FROM usage_day"));
        var other = new Envelope(e.serialized().replace("weather","another"),e.units(),e.identityVersion(),e.identityHash());
        assertNotEquals(other,e);
        var wrong = new Dispatch(claim,other,work.deadline(),work.remainingNanos(),work.reservationId());
        assertFalse(restarted.finish(wrong,result,1));
        assertEquals("14000",scalar("SELECT used_units FROM usage_day"));
        assertFalse(restarted.finish(work,result,1));
        assertFalse(restarted.finish(work,result,1));
        assertEquals(Integer.toString(e.units()+2),scalar("SELECT used_units FROM usage_day"));
        assertEquals("CANCELLED",store.snapshot(OWNER,receipt.attemptId()).status());
        assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
        assertEquals("1",scalar("SELECT count(*) FROM offline_call WHERE review_required AND proof_id IS NOT NULL"));

        var next = store.accept(OWNER,UUID.randomUUID(),"Synthetic rejection").receipt();
        var second = life.prepareWorker(life.claim(next.attemptId()).orElseThrow()).orElseThrow();
        life.rejectDispatch(second);
        assertFalse(life.initiate(second,new FutureTask<>(()->"unexpected")));
        assertEquals("FAILED",store.snapshot(OWNER,next.attemptId()).status());
        assertEquals("0",scalar("SELECT reserved_units FROM usage_day"));
        assertEquals(Integer.toString(e.units()+2),scalar("SELECT used_units FROM usage_day"));
        assertEquals("1",scalar("SELECT count(*) FROM offline_call WHERE no_handoff_id IS NOT NULL AND crossing_at IS NULL"));
    }
}
