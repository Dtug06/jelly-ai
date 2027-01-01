package com.jellyai;

import com.jellyai.conversation.ConversationWorker;
import com.jellyai.gateway.ModelGateway;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S4RestartOnceTest {
    @Test void atlas_restart_once() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup = new S3AdmissionTest();
        var store = setup.offline();
        var starts = new AtomicInteger();
        ModelGateway gateway = (request,deadline,cancelled) -> {
            starts.incrementAndGet();
            throw new AssertionError("Recovered work dispatched");
        };
        int charged = 0;
        for (String point : java.util.List.of("queueDeadline","lease","cancel","deadline")) {
            var key = UUID.randomUUID();
            String text = "Synthetic " + point;
            var id = store.accept(OWNER,key,text).receipt().attemptId();
            var pending = new ArrayBlockingQueue<Runnable>(1);
            var lifecycle = setup.fixture.lifecycle(setup.clock);
            var restarted = setup.fixture.lifecycle(setup.clock);
            try (var old = new ConversationWorker(lifecycle,gateway,pending::add);
                 var fresh = new ConversationWorker(restarted,gateway,Runnable::run)) {
                if (!point.equals("queueDeadline")) {
                    old.tick();
                    assertEquals(1,pending.size());
                    assertEquals("56000",scalar("SELECT sum(reserved_units) FROM usage_day"));
                    charged += 14000;
                }
                if (point.equals("cancel")) restarted.cancel(OWNER,id);
                else setup.clock.advance(point.equals("lease") ? 30 : 120);
                fresh.tick();
                old.heartbeat();
                if (!pending.isEmpty()) pending.remove().run();
                fresh.tick();
                restarted.cancel(OWNER,id);
                assertEquals(0,restarted.recover());
                var snapshot = store.snapshot(OWNER,id);
                assertEquals(point.equals("cancel") ? "CANCELLED" : "FAILED",snapshot.status(),point);
                if (!point.equals("cancel")) assertEquals(point.equals("lease") ? "LEASE_EXPIRED" : "DEADLINE_EXCEEDED",snapshot.error().code());
                assertFalse(store.accept(OWNER,key,text).created());
                assertEquals(0,starts.get());
                assertEquals("0",scalar("SELECT count(*) FROM offline_call WHERE crossing_at IS NOT NULL"));
                assertEquals("0",scalar("SELECT sum(reserved_units) FROM usage_day"));
                assertEquals(Integer.toString(charged),scalar("SELECT sum(used_units) FROM usage_day"));
                assertEquals(Integer.toString(charged),scalar("SELECT sum(settled_units) FROM offline_chat_hold"));
            }
        }
        assertEquals("4",scalar("SELECT count(*) FROM attempt"));
        // fixtureThrough seeds seq 1 before these four sends.
        assertEquals("4",scalar("SELECT count(*) FROM evidence WHERE message_id IS NOT NULL AND source_seq>1"));
        assertEquals("4",scalar("SELECT count(DISTINCT message_id) FROM evidence WHERE source_seq>1"));
        assertEquals("4",scalar("SELECT count(*) FROM offline_chat_hold WHERE settled_units IS NOT NULL"));
        assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
    }
}
