package com.jellyai;

import com.jellyai.gateway.ModelGateway.*;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3FenceTest {
    @Test void concurrentClaimAndStalePermissions() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        var store=setup.offline();
        var left=setup.fixture.lifecycle(setup.clock);
        var right=setup.fixture.lifecycle(setup.clock);
        var id=store.accept(OWNER,UUID.randomUUID(),"Synthetic weather").receipt().attemptId();
        var start=new CyclicBarrier(2);
        var calls=new AtomicInteger();
        try(var pool=Executors.newFixedThreadPool(2)){
            var a=pool.submit(()->{start.await(5,TimeUnit.SECONDS);return left.claim(id);});
            var b=pool.submit(()->{start.await(5,TimeUnit.SECONDS);return right.claim(id);});
            var one=a.get(10,TimeUnit.SECONDS);
            var two=b.get(10,TimeUnit.SECONDS);
            assertNotEquals(one.isPresent(),two.isPresent());
            var winner=one.isPresent()?left:right;
            var work=winner.prepareWorker(one.or(()->two).orElseThrow()).orElseThrow();
            assertEquals("1",scalar("SELECT count(*) FROM offline_call"));
            sql("UPDATE settings SET epoch=epoch+1");
            assertFalse(winner.initiate(work,new FutureTask<>(calls::incrementAndGet)));
            assertEquals("CANCELLED",store.snapshot(OWNER,id).status());
            assertEquals("0",scalar("SELECT used_units+reserved_units FROM usage_day"));
        }
        var second=store.accept(OWNER,UUID.randomUUID(),"Synthetic local time").receipt().attemptId();
        var work=left.prepareWorker(left.claim(second).orElseThrow()).orElseThrow();
        var task=new FutureTask<>(()->{
            calls.incrementAndGet();
            return new Result(Kind.COMPLETE,"ok",null,new Usage(UsageKind.KNOWN,work.envelope().units(),2));
        });
        assertTrue(left.initiate(work,task));
        var result=task.get(5,TimeUnit.SECONDS);
        assertEquals(1,calls.get());
        // Isolate a persisted privacy invalidation independently of the epoch guard.
        sql("UPDATE attempt SET privacy_invalid=true WHERE status='RUNNING'");
        assertFalse(left.finish(work,result,1));
        assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
        assertEquals("2",scalar("SELECT count(*) FROM attempt WHERE status='CANCELLED'"));
        assertEquals("0",scalar("SELECT reserved_units FROM usage_day"));
        assertEquals(Integer.toString(work.envelope().units()+2),scalar("SELECT used_units FROM usage_day"));
    }
}
