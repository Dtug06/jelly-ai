package com.jellyai;

import com.jellyai.account.*;
import com.jellyai.conversation.ConversationWorker;
import com.jellyai.evidence.RecallGrants;
import com.jellyai.gateway.ModelGateway;
import com.jellyai.gateway.ModelGateway.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3LoopPrivacyTest {
    @Test void privacyBarriersBetweenRounds() throws Exception {
        S3AdmissionTest.migrate();
        sql("UPDATE timeline SET next_seq=2");
        var setup=new S3AdmissionTest();
        var recent=setup.fixture.paired(setup.clock);
        var ds=setup.fixture.ds();
        var db=JdbcClient.create(ds);
        var fence=new OwnerFence();
        var grants=new RecallGrants(db,new DataSourceTransactionManager(ds),new OwnerPolicies(db),fence,setup.clock);
        var life=setup.fixture.lifecycle(setup.clock,ds,fence);
        var store=setup.offline();
        var batch=List.of(new ToolCall("local","get_time",Map.of()));
        int size=new tools.jackson.databind.json.JsonMapper().writeValueAsBytes(batch).length;
        for(String mode:List.of("pending-tool","pending-final","revoke-tool","revoke-final")){
            boolean pending=mode.startsWith("pending");
            boolean tool=mode.endsWith("tool");
            var id=store.accept(OWNER,UUID.randomUUID(),"How should you explain code to me?").receipt().attemptId();
            var rounds=new AtomicInteger();
            Runnable withdraw=()->{
                assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());
                if(pending)FixturePrivacyGate.pending(fence,OWNER);
                else if(tool)assertTrue(grants.revoke(OWNER,recent,RecallGrants.Purpose.RECENT_RECALL));
                else assertTrue(grants.revoke(OWNER,ROOT,RecallGrants.Purpose.DERIVED_RECALL));
            };
            ModelGateway gateway=(request,deadline,cancel)->{
                if(rounds.incrementAndGet()==1)return new Result(Kind.TOOL_BATCH,null,null,
                    new Usage(UsageKind.KNOWN,request.units(),size),batch);
                withdraw.run();
                return new Result(Kind.COMPLETE,"stale",null,new Usage(UsageKind.KNOWN,request.units(),5));
            };
            try(var worker=new ConversationWorker(life,gateway,Runnable::run,()->{
                if(tool)withdraw.run();
                return setup.clock.instant();
            })){
                if(pending){
                    assertEquals("MANIFEST_PENDING",assertThrows(IllegalStateException.class,worker::tick).getMessage());
                    assertThrows(IllegalStateException.class,worker::tick);
                    FixturePrivacyGate.clear(fence,OWNER);
                    setup.clock.advance(31);
                }else worker.tick();
                worker.tick();
            }
            assertEquals("1",scalar("SELECT count(*) FROM attempt_memory_root WHERE source_id='"+ROOT+"' AND attempt_id='"+id+"'"),mode);
            if(mode.equals("revoke-tool"))assertEquals("1",scalar("SELECT count(*) FROM attempt_evidence WHERE attempt_id='"+id+"' AND evidence_id='"+recent+"'"));
            assertEquals(tool?1:2,rounds.get(),mode);
            assertEquals(pending?"FAILED":"CANCELLED",store.snapshot(OWNER,id).status(),mode);
            assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
            assertEquals("0",scalar("SELECT sum(reserved_units) FROM usage_day"));
        }
    }
}
