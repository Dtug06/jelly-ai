package com.jellyai;

import com.jellyai.context.RecallCatalog;
import com.jellyai.context.SyntheticContext.Envelope;
import com.jellyai.conversation.AttemptLifecycle.CallProof;
import com.jellyai.conversation.TimeRounds;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3EnvelopeTest {
    @Test void onlyRebuiltRequestsMayCross() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        var store=setup.offline();
        var life=setup.fixture.lifecycle(setup.clock);
        assertAll(java.util.List.of(false,true).stream().map(registered->()->{
            var id=store.accept(OWNER,UUID.randomUUID(),"Synthetic weather").receipt().attemptId();
            var work=life.prepareWorker(life.claim(id).orElseThrow()).orElseThrow();
            try{
                var first=new FutureTask<>(()->"plan");
                assertTrue(life.initiate(work,first));
                var original=work.envelope();
                var proof=new CallProof(work.claim(),work.reservationId(),1,Long.parseLong(scalar("SELECT epoch FROM settings")),
                    RecallCatalog.digest(original.serialized()),original.units(),first.get().length(),UUID.randomUUID());
                var base=registered?new TimeRounds().next(life,work,proof):original;
                var changed=new Envelope(base.serialized().replace("weather","another"),base.units(),base.identityVersion(),base.identityHash());
                assertNotEquals(base,changed);
                assertFalse(life.initiateContinuation(work,proof,changed,new FutureTask<>(()->"unexpected")),"registered="+registered);
                assertEquals("0",scalar("SELECT count(*) FROM offline_call WHERE ordinal>1"));
            }finally{life.cancel(OWNER,id);life.forgetPending(work);}
        }));
    }
}
