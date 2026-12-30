package com.jellyai;

import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3RecoveryTest {
    @Test void expiredLeaseIsNeverReplayed() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        var store=setup.offline();
        int total=0;
        for(String point:java.util.List.of("claimed","intent","closed","sent")){
            var life=setup.fixture.lifecycle(setup.clock);
            var id=store.accept(OWNER,UUID.randomUUID(),"Synthetic "+point).receipt().attemptId();
            var claim=life.claim(id).orElseThrow();
            if(!point.equals("claimed")){
                var work=life.prepareWorker(claim).orElseThrow();
                if(point.equals("closed"))life.rejectDispatch(work);
                if(point.equals("sent")){
                    var sent=new FutureTask<>(()->true);
                    assertTrue(life.initiate(work,sent));
                    assertTrue(sent.get(5,TimeUnit.SECONDS));
                }
                life.forgetPending(work);
            }
            setup.clock.advance(31);
            var fresh=setup.fixture.lifecycle(setup.clock);
            assertEquals(point.equals("closed")?0:1,fresh.recover(),point);
            assertEquals(0,setup.fixture.lifecycle(setup.clock).recover());
            assertTrue(fresh.claim(id).isEmpty());
            assertTrue(fresh.nextQueued().isEmpty());
            assertEquals("FAILED",store.snapshot(OWNER,id).status());
            if(point.equals("intent")||point.equals("sent"))total+=14000;
            assertEquals(Integer.toString(total),scalar("SELECT sum(used_units) FROM usage_day"),point);
            assertEquals("0",scalar("SELECT sum(reserved_units) FROM usage_day"));
        }
        assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
    }
}
