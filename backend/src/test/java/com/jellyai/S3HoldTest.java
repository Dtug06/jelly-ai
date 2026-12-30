package com.jellyai;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3HoldTest {
    @Test void cancelBeforeIntentReleasesOnce() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup = new S3AdmissionTest();
        var store = setup.offline();
        var life = setup.fixture.lifecycle(setup.clock);
        var first = store.accept(OWNER,UUID.randomUUID(),"Synthetic weather").receipt();
        life.cancel(OWNER,first.attemptId());
        assertEquals("CANCELLED",store.snapshot(OWNER,first.attemptId()).status());
        assertEquals("0",scalar("SELECT sum(reserved_units+used_units) FROM usage_day"));
        var second = store.accept(OWNER,UUID.randomUUID(),"Synthetic local time").receipt();
        life.cancel(OWNER,first.attemptId());
        assertEquals("56000",scalar("SELECT sum(reserved_units) FROM usage_day"));
        assertEquals("0",scalar("SELECT sum(used_units) FROM usage_day"));

        var claim = life.claim(second.attemptId()).orElseThrow();
        var dispatch = life.prepareWorker(claim).orElseThrow();
        assertEquals("56000",scalar("SELECT sum(reserved_units) FROM usage_day"));
        assertEquals(dispatch.reservationId().toString(),scalar("SELECT reservation_id FROM offline_chat_hold WHERE settled_units IS NULL"));
        life.forgetPending(dispatch);
        setup.fixture.lifecycle(setup.clock).cancel(OWNER,second.attemptId());
        assertEquals("0",scalar("SELECT sum(reserved_units) FROM usage_day"));
        assertEquals("14000",scalar("SELECT sum(used_units) FROM usage_day"));

        var third = store.accept(OWNER,UUID.randomUUID(),"Synthetic before intent").receipt();
        life.claim(third.attemptId()).orElseThrow();
        life.cancel(OWNER,third.attemptId());
        assertEquals("0",scalar("SELECT sum(reserved_units) FROM usage_day"));
        assertEquals("14000",scalar("SELECT sum(used_units) FROM usage_day"));
    }
}
