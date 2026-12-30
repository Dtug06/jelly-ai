package com.jellyai;

import com.jellyai.gateway.ModelGateway.*;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3FirstProofTest {
    @Test void deniedPublicationRetainsObservation() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        var store=setup.offline();
        var life=setup.fixture.lifecycle(setup.clock);
        var id=store.accept(OWNER,UUID.randomUUID(),"Synthetic weather").receipt().attemptId();
        var work=life.prepareWorker(life.claim(id).orElseThrow()).orElseThrow();
        int input=work.envelope().units();
        var response=new FutureTask<>(()->new Result(Kind.COMPLETE,"é",null,Usage.unknown()));
        assertTrue(life.initiate(work,response));
        sql("UPDATE settings SET epoch=epoch+1");
        assertFalse(life.finish(work,response.get(5,TimeUnit.SECONDS),1));
        assertEquals("CANCELLED",store.snapshot(OWNER,id).status());
        var again=setup.fixture.lifecycle(setup.clock);
        assertFalse(again.finish(work,new Result(Kind.COMPLETE,"x",null,new Usage(UsageKind.KNOWN,input,1)),1));
        assertEquals("14000",scalar("SELECT used_units FROM usage_day"));
        assertEquals("t",scalar("SELECT review_required FROM offline_call"));
        var correct=new Result(Kind.COMPLETE,"é",null,new Usage(UsageKind.KNOWN,input,2));
        assertFalse(again.finish(work,correct,1));
        assertFalse(again.finish(work,correct,1));
        assertEquals(Integer.toString(input+2),scalar("SELECT used_units FROM usage_day"));
        assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
        assertEquals(correct.usage().proofId().toString(),scalar("SELECT proof_id FROM offline_call"));

        var second=store.accept(OWNER,UUID.randomUUID(),"Synthetic weather").receipt().attemptId();
        var next=life.prepareWorker(life.claim(second).orElseThrow()).orElseThrow();
        var another=new FutureTask<>(()->new Result(Kind.COMPLETE,"é",null,Usage.unknown()));
        assertTrue(life.initiate(next,another));
        var unknown=another.get(5,TimeUnit.SECONDS);
        assertTrue(life.finish(next,unknown,1));
        int units=next.envelope().units();
        var reused=new Result(Kind.COMPLETE,"é",null,new Usage(UsageKind.KNOWN,units,2,correct.usage().proofId()));
        assertFalse(again.finish(next,reused,1));
        assertEquals(Integer.toString(input+2+14000),scalar("SELECT used_units FROM usage_day"));
        assertEquals("2",scalar("SELECT count(*) FROM offline_call WHERE review_required"));
        assertFalse(again.finish(next,new Result(Kind.COMPLETE,"xx",null,new Usage(UsageKind.KNOWN,units,2)),1));
        assertEquals("1",scalar("SELECT count(*) FROM offline_call WHERE proof_id IS NOT NULL"));
        var verified=new Result(Kind.COMPLETE,"é",null,new Usage(UsageKind.KNOWN,units,2));
        assertFalse(again.finish(next,verified,1));
        assertFalse(again.finish(next,unknown,1));
        assertEquals(Integer.toString(input+2+units+2),scalar("SELECT used_units FROM usage_day"));

        int prior=input+2+units+2;
        for(String body:java.util.List.of("é","é".repeat(1000)+"x")){
            var attempt=store.accept(OWNER,UUID.randomUUID(),"Synthetic bad usage").receipt().attemptId();
            var current=life.prepareWorker(life.claim(attempt).orElseThrow()).orElseThrow();
            int size=current.envelope().units();
            var malformed=new FutureTask<>(()->new Result(Kind.COMPLETE,body,null,new Usage(UsageKind.KNOWN,size,1)));
            assertTrue(life.initiate(current,malformed));
            assertFalse(life.finish(current,malformed.get(5,TimeUnit.SECONDS),1));
            assertEquals("FAILED",store.snapshot(OWNER,attempt).status());
            var fresh=setup.fixture.lifecycle(setup.clock);
            assertFalse(fresh.finish(current,new Result(Kind.COMPLETE,"x",null,new Usage(UsageKind.KNOWN,size,1)),1));
            prior+=14000;
            assertEquals(Integer.toString(prior),scalar("SELECT used_units FROM usage_day"));
            assertEquals("1",scalar("SELECT count(*) FROM offline_call WHERE reservation_id='"+current.reservationId()+"' AND review_required AND proof_id IS NULL"));
            assertEquals("1",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
        }
    }
}
