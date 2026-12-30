package com.jellyai;

import com.jellyai.conversation.ConversationFault;
import com.jellyai.conversation.ConversationStore;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3AllowanceTest {
    @Test void lastAllowanceAndReplay() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        sql("INSERT INTO usage_day(owner,day_utc,used_units) SELECT id,(clock_timestamp() AT TIME ZONE 'UTC')::date,84001 FROM account");
        var setup = new S3AdmissionTest();
        var store = setup.offline();
        var life = setup.fixture.lifecycle(setup.clock);
        var key = UUID.randomUUID();
        var text = "a".repeat(8000);
        var failed = store.accept(OWNER,key,text);
        assertTrue(failed.created());
        var receipt = failed.receipt();
        assertEquals("FAILED",receipt.status());
        assertEquals(new ConversationStore.AttemptError("BUDGET_EXCEEDED",false),
            store.snapshot(OWNER,receipt.attemptId()).error());
        assertTrue(life.nextQueued().isEmpty());
        assertEquals("0",scalar("SELECT count(*) FROM offline_chat_hold"));
        assertEquals("84001",scalar("SELECT used_units+reserved_units FROM usage_day"));
        assertEquals("IDEMPOTENCY_CONFLICT",assertThrows(ConversationFault.class,
            ()->store.accept(OWNER,key,text+"a")).code());
        assertEquals("INVALID_INPUT",assertThrows(ConversationFault.class,
            ()->store.accept(OWNER,UUID.randomUUID(),text+"a")).code());

        sql("UPDATE usage_day SET used_units=84000");
        var retry = UUID.randomUUID();
        var start = new CyclicBarrier(2);
        var another = setup.offline();
        try(var pool = Executors.newFixedThreadPool(2)){
            var left = pool.submit(()->{
                start.await(5,TimeUnit.SECONDS);
                return store.retry(OWNER,receipt.turnId(),retry);
            });
            var right = pool.submit(()->{
                start.await(5,TimeUnit.SECONDS);
                return another.retry(OWNER,receipt.turnId(),retry);
            });
            var a = left.get(10,TimeUnit.SECONDS);
            var b = right.get(10,TimeUnit.SECONDS);
            assertNotEquals(a.created(),b.created());
            assertEquals(a.receipt(),b.receipt());
            assertEquals("QUEUED",a.receipt().status());
            assertEquals(a.receipt().attemptId(),life.nextQueued().orElseThrow());
        }
        assertEquals(new ConversationStore.Accepted(receipt,false),store.accept(OWNER,key,text));
        assertEquals("56000",scalar("SELECT reserved_units FROM usage_day"));
        assertEquals("84000",scalar("SELECT used_units FROM usage_day"));
        assertEquals("1",scalar("SELECT count(*) FROM offline_chat_hold"));
        assertEquals("2",scalar("SELECT count(*) FROM evidence"));
        assertEquals("2",scalar("SELECT count(*) FROM message"));
        assertEquals("2",scalar("SELECT count(*) FROM attempt"));
        life.cancel(OWNER,life.nextQueued().orElseThrow());
        var next = UUID.randomUUID();
        var before = scalar("SELECT next_seq FROM timeline");
        var version = scalar("SELECT version FROM usage_day");
        // Inject a failure on the final insert after the conditional day update.
        sql("ALTER TABLE offline_chat_hold ADD CONSTRAINT synthetic_failure CHECK(false) NOT VALID");
        try {
            assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                ()->store.accept(OWNER,next,"Synthetic rollback"));
        } finally {
            sql("ALTER TABLE offline_chat_hold DROP CONSTRAINT synthetic_failure");
        }
        assertEquals(before,scalar("SELECT next_seq FROM timeline"));
        assertEquals(version,scalar("SELECT version FROM usage_day"));
        assertEquals("0",scalar("SELECT reserved_units FROM usage_day"));
        assertEquals("2",scalar("SELECT count(*) FROM evidence"));
        assertEquals("2",scalar("SELECT count(*) FROM message"));
        assertEquals("2",scalar("SELECT count(*) FROM attempt"));
        assertEquals("2",scalar("SELECT count(*) FROM turn"));
        var competing=UUID.randomUUID();
        var barrier=new CyclicBarrier(2);
        java.util.function.BiFunction<ConversationStore,UUID,String> race=(target,client)->{
            try{
                return target.accept(OWNER,client,"Synthetic rollback").receipt().status();
            }catch(ConversationFault fault){
                assertEquals(409,fault.status());
                return fault.code();
            }
        };
        try(var pool=Executors.newFixedThreadPool(2)){
            var a=pool.submit(()->{barrier.await(5,TimeUnit.SECONDS);return race.apply(store,next);});
            var b=pool.submit(()->{barrier.await(5,TimeUnit.SECONDS);return race.apply(another,competing);});
            var left=a.get(10,TimeUnit.SECONDS);
            var right=b.get(10,TimeUnit.SECONDS);
            assertEquals(java.util.Set.of("GENERATION_BUSY","QUEUED"),java.util.Set.of(left,right));
            var winner=left.equals("QUEUED")?next:competing;
            assertFalse(store.accept(OWNER,winner,"Synthetic rollback").created());
        }
        assertEquals("1",scalar("SELECT count(*) FROM offline_chat_hold WHERE settled_units IS NULL"));
        assertEquals("56000",scalar("SELECT reserved_units FROM usage_day"));
        assertEquals("84000",scalar("SELECT used_units FROM usage_day"));
    }
}
