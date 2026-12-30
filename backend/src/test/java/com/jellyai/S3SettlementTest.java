package com.jellyai;

import java.util.UUID;
import com.jellyai.conversation.AttemptLifecycle.CallProof;
import com.jellyai.context.RecallCatalog;
import com.jellyai.context.SyntheticContext.Envelope;
import java.util.concurrent.FutureTask;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3SettlementTest {
    // Only connections from this fixture resolve the synthetic database clock.
    private static final class MidnightFixture extends S104PostgresTest {
        @Override DriverManagerDataSource ds(){
            var ds=super.ds();
            var props=new java.util.Properties();
            props.setProperty("currentSchema","synthetic_time,pg_catalog,public");
            ds.setConnectionProperties(props);
            return ds;
        }
    }

    @Test void recoverTwoCrossings() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        sql("""
            CREATE SCHEMA synthetic_time;
            CREATE TABLE synthetic_time.instant(t timestamptz NOT NULL);
            INSERT INTO synthetic_time.instant VALUES ('2026-12-20T23:59:59Z');
            CREATE FUNCTION synthetic_time.clock_timestamp() RETURNS timestamptz
            LANGUAGE sql VOLATILE AS 'SELECT t FROM synthetic_time.instant'
            """);
        var fixture = new MidnightFixture();
        var clock = new MutableClock();
        var store = fixture.store(clock);
        try (var ctx = new AnnotationConfigApplicationContext()) {
            ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource(
                "synthetic", java.util.Map.of("jelly.s3.offline","true")));
            ctx.refresh();
            ctx.getAutowireCapableBeanFactory().autowireBean(store);
        }
        var life = fixture.lifecycle(clock);
        var key = UUID.randomUUID();
        sql("INSERT INTO usage_day(owner,day_utc,used_units) SELECT id,'2026-12-20',84000 FROM account");
        var barrier=new java.util.concurrent.CyclicBarrier(2);
        java.util.concurrent.Callable<com.jellyai.conversation.ConversationStore.Accepted> send=()->{
            barrier.await(5,java.util.concurrent.TimeUnit.SECONDS);
            return store.accept(OWNER,key,"Synthetic weather"+"x".repeat(500));
        };
        com.jellyai.conversation.ConversationStore.Receipt receipt;
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var left=pool.submit(send);
            var right=pool.submit(send);
            var a=left.get(10,java.util.concurrent.TimeUnit.SECONDS);
            var b=right.get(10,java.util.concurrent.TimeUnit.SECONDS);
            assertNotEquals(a.created(),b.created());
            assertEquals(a.receipt(),b.receipt());
            receipt=a.receipt();
        }
        assertEquals("QUEUED",receipt.status());
        assertEquals("1",scalar("SELECT count(*) FROM offline_chat_hold"));
        assertEquals("56000",scalar("SELECT reserved_units FROM usage_day"));
        assertEquals("2026-12-20",scalar("SELECT day_utc FROM offline_chat_hold"));
        sql("UPDATE synthetic_time.instant SET t='2026-12-21T00:00:00Z'");
        clock.advance(1);
        assertEquals(receipt,store.accept(OWNER,key,"Synthetic weather"+"x".repeat(500)).receipt());
        assertEquals("1",scalar("SELECT count(*) FROM usage_day"));
        var claim = life.claim(receipt.attemptId()).orElseThrow();
        var work = life.prepareWorker(claim).orElseThrow();
        var first=new FutureTask<>(()->"p".repeat(3000-work.envelope().units()));
        assertTrue(life.initiate(work,first));
        long epoch=Long.parseLong(scalar("SELECT epoch FROM attempt"));
        var prior=new CallProof(claim,work.reservationId(),1,epoch,RecallCatalog.digest(work.envelope().serialized()),
            work.envelope().units(),first.get(5,java.util.concurrent.TimeUnit.SECONDS).length(),UUID.randomUUID());
        var next=new com.jellyai.conversation.TimeRounds().next(life,work,prior);
        var calls=new java.util.concurrent.atomic.AtomicInteger();
        var second=new FutureTask<>(calls::incrementAndGet);
        assertTrue(life.initiateContinuation(work,prior,next,second));
        assertEquals(1,second.get(5,java.util.concurrent.TimeUnit.SECONDS));
        assertFalse(life.initiateContinuation(work,prior,next,new FutureTask<>(calls::incrementAndGet)));
        assertEquals("2",scalar("SELECT count(*) FROM offline_call WHERE crossing_at IS NOT NULL"));
        life.forgetPending(work);
        var restarted = fixture.lifecycle(clock);
        restarted.cancel(OWNER,receipt.attemptId());
        assertEquals("101000",scalar("SELECT used_units FROM usage_day"));
        assertEquals("17000",scalar("SELECT settled_units FROM offline_chat_hold"));
        assertEquals("0",scalar("SELECT reserved_units FROM usage_day"));
        var retry = store.retry(OWNER,receipt.turnId(),UUID.randomUUID());
        assertEquals("QUEUED",retry.receipt().status());
        assertEquals("56000",scalar("SELECT reserved_units FROM usage_day WHERE day_utc='2026-12-21'"));
        var proof=new CallProof(claim,work.reservationId(),2,epoch,RecallCatalog.digest(next.serialized()),next.units(),4000-next.units(),UUID.randomUUID());
        assertFalse(life.initiateContinuation(work,proof,next,new FutureTask<>(calls::incrementAndGet)));
        assertTrue(restarted.reconcileContinuation(proof));
        assertEquals("91000",scalar("SELECT used_units FROM usage_day WHERE day_utc='2026-12-20'"));
        var again=fixture.lifecycle(clock);
        assertFalse(again.reconcileContinuation(proof));
        assertEquals("0",scalar("SELECT count(*) FROM offline_call WHERE review_required"));
        assertFalse(again.reconcileContinuation(new CallProof(claim,work.reservationId(),2,epoch,
            proof.digest(),next.units(),proof.output()-1,UUID.randomUUID())));
        assertEquals("1",scalar("SELECT count(*) FROM offline_call WHERE review_required"));
        assertEquals("7000",scalar("SELECT settled_units FROM offline_chat_hold WHERE day_utc='2026-12-20'"));
        assertEquals("91000",scalar("SELECT used_units FROM usage_day WHERE day_utc='2026-12-20'"));
        assertEquals("0",scalar("SELECT used_units FROM usage_day WHERE day_utc='2026-12-21'"));
        assertEquals("56000",scalar("SELECT reserved_units FROM usage_day WHERE day_utc='2026-12-21'"));
        assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
        assertEquals("CANCELLED",store.snapshot(OWNER,receipt.attemptId()).status());
    }
}
