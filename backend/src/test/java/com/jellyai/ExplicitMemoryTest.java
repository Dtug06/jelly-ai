package com.jellyai;

import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ExplicitMemoryTest {
    final DerivedSupportTest flow = new DerivedSupportTest();
    @BeforeAll static void prepare() throws Exception { fixture(); }
    @BeforeEach void seed() throws Exception { sql("DELETE FROM policy_use; DELETE FROM durable_memory_consent"); flow.seed(); }

    @Test void protectManualEdit() throws Exception {
        flow.accept(DerivedSupportTest.RAW);
        flow.enable();
        UUID key = UUID.randomUUID();
        flow.tick("preference",()->{},r->flow.policy.edit(key,flow.block,1,DerivedSupportTest.SWITCH));
        assertNotNull(flow.calls.getFirst().support());
        assertEquals("true|true|2|"+DerivedSupportTest.SWITCH,
            scalar("SELECT pinned||'|'||manual||'|'||version||'|'||text FROM memory_block WHERE id='"+flow.block+"'"));
        assertEquals("1",scalar("SELECT count(*) FROM memory_block"));
        assertEquals("true",scalar("SELECT synthesis_excluded::text FROM evidence WHERE id='"+ROOT+"'"));
        assertEquals("USER_EDIT_TEXT",scalar("SELECT kind FROM evidence JOIN memory_support ON evidence.id=source_id"));
        assertEquals("1",scalar("SELECT synthesis_cursor FROM settings"));
        assertEquals("KNOWN",scalar("SELECT state FROM memory_call WHERE job_id IN (SELECT id FROM memory_job WHERE source_seq=2 AND kind='AUTO')"));
    }

    @Test void skipEditInAutoScan() throws Exception {
        var key = UUID.randomUUID();
        var first = flow.policy.edit(key,flow.block,1,DerivedSupportTest.SWITCH).orElseThrow();
        assertEquals(first,flow.policy.edit(key,flow.block,1,DerivedSupportTest.SWITCH).orElseThrow());
        assertEquals("1",scalar("SELECT synthesis_cursor FROM settings"));
        flow.accept(DerivedSupportTest.RAW);
        flow.tick("preference",()->{},r->fail("edit is not a trigger"));
        assertEquals("2",scalar("SELECT synthesis_cursor FROM settings"));
        assertEquals("SKIP",scalar("SELECT processing_outcome FROM evidence WHERE source_seq=2"));
        flow.tick("preference",()->{},r->{});
        assertEquals(1,flow.calls.size());
        assertNull(flow.calls.getFirst().support());
    }

    @Test void denyUnknownEdit() throws Exception {
        for (String text : new String[]{PolicyConsentTest.A,"unknown",DerivedSupportTest.QUOTED,""}) {
            assertTrue(flow.policy.edit(UUID.randomUUID(),flow.block,1,text).isEmpty());
        }
        assertEquals("2",scalar("SELECT next_source_seq FROM settings"));
        assertEquals("1",scalar("SELECT count(*) FROM evidence"));
        assertEquals("0",scalar("SELECT count(*) FROM policy_receipt WHERE operation='EDIT'"));
    }

    @Test void pinAndCoreInPlace() throws Exception {
        var key = UUID.randomUUID();
        flow.policy.flags(key,flow.block,1,true,true);
        assertEquals("true|CORE|2",scalar("SELECT pinned||'|'||priority||'|'||version FROM memory_block"));
        flow.policy.flags(key,flow.block,1,true,true);
        assertThrows(IllegalStateException.class,()->flow.policy.flags(key,flow.block,1,false,true));
        assertThrows(IllegalStateException.class,()->flow.policy.edit(UUID.randomUUID(),flow.block,1,DerivedSupportTest.RAW));
        assertEquals("1",scalar("SELECT count(*) FROM memory_support"));
        assertEquals("1",scalar("SELECT count(*) FROM evidence"));
    }

    @Test void explicitWithAutoOff() throws Exception {
        flow.policy.settings(UUID.randomUUID(),2,false,false).orElseThrow();
        var key = UUID.randomUUID();
        var input = DerivedSupportTest.SWITCH;
        var pending = flow.policy.remember(key,input);
        assertTrue(pending.isPresent(),"expected accepted explicit work with auto off");
        var receipt = pending.get();
        assertEquals(202,receipt.status());
        assertEquals("PENDING",receipt.state());
        assertEquals("1",scalar("SELECT count(*) FROM memory_block"));
        assertEquals(receipt,flow.policy.remember(key,input).orElseThrow());
        assertThrows(IllegalStateException.class,()->flow.policy.remember(key,DerivedSupportTest.RAW));
        flow.trigger=ROOT;
        flow.tick("preference",()->{},r->assertNull(r.support()));
        assertEquals(1,flow.calls.size());
        assertEquals("COMPLETED|PROCESSED",scalar("SELECT state||'|'||outcome FROM memory_job WHERE id='"+receipt.job()+"'"));
        assertEquals("1",scalar("SELECT count(*) FROM memory_support s JOIN evidence e ON e.id=s.source_id WHERE kind='USER_EXPLICIT_TEXT' AND e.message_id IS NULL"));
        assertEquals("1",scalar("SELECT synthesis_cursor FROM settings"));
        assertEquals(receipt,flow.policy.remember(key,input).orElseThrow());
        assertEquals("2",scalar("SELECT count(*) FROM evidence"));
    }

    @Test void cancelPending() throws Exception {
        var key = UUID.randomUUID();
        var pending = flow.policy.remember(key,DerivedSupportTest.RAW);
        assertTrue(pending.isPresent(),"pending job must be cancellable");
        var job = pending.get().job();
        assertTrue(flow.policy.cancel(job));
        assertTrue(flow.policy.cancel(job));
        flow.trigger=ROOT;
        flow.tick("preference",()->{},r->fail());
        assertEquals("CANCELLED",scalar("SELECT reason FROM memory_job WHERE id='"+job+"'"));
        assertEquals("1",scalar("SELECT count(*) FROM memory_block"));
        assertEquals(pending,flow.policy.remember(key,DerivedSupportTest.RAW));
    }

    @Test void denyUnknownNewText() throws Exception {
        for(String s:new String[]{PolicyConsentTest.A,DerivedSupportTest.QUOTED,"unrecognized",""})
            assertTrue(flow.policy.remember(UUID.randomUUID(),s).isEmpty());
        assertEquals("2",scalar("SELECT next_source_seq FROM settings"));
        assertEquals("1",scalar("SELECT count(*) FROM evidence"));
        assertEquals("1",scalar("SELECT count(*) FROM memory_job"));
    }

    private void grantSensitive() throws Exception {
        flow.accept(PolicyConsentTest.A);
        assertTrue(flow.policy.attest(flow.trigger,"S201-A"));
        assertTrue(flow.policy.select(UUID.randomUUID(),flow.trigger,1).isEmpty());
        flow.policy.apply(UUID.randomUUID(),com.jellyai.account.PolicyActions.Action.GRANT,null,
                new com.jellyai.account.PolicyActions.Target(flow.trigger,0,0));
    }

    @Test void selectedSensitive() throws Exception {
        grantSensitive();
        assertTrue(flow.policy.select(UUID.randomUUID(),flow.trigger,2).isEmpty());
        var pending = flow.policy.select(UUID.randomUUID(),flow.trigger,1);
        assertTrue(pending.isPresent(),"explicit selection with fresh consent");
        flow.tick("preference",()->{},r->assertNull(r.support()));
        assertEquals(1,flow.calls.size());
        assertEquals("2",scalar("SELECT count(*) FROM evidence"));
        assertEquals("1",scalar("SELECT count(*) FROM memory_block WHERE source_id='"+flow.trigger+"'"));
        assertEquals("1",scalar("SELECT synthesis_cursor FROM settings"));
        flow.tick("preference",()->{},r->fail("no automatic duplicate"));
        assertEquals("2",scalar("SELECT synthesis_cursor FROM settings"));
    }

    @Test void revokeSelected() throws Exception {
        grantSensitive();
        var pending=flow.policy.select(UUID.randomUUID(),flow.trigger,1);
        assertTrue(pending.isPresent(),"authorized before revoke");
        flow.tick("preference",()->{},r->flow.policy.apply(UUID.randomUUID(),
            com.jellyai.account.PolicyActions.Action.REVOKE,null,
            new com.jellyai.account.PolicyActions.Target(flow.trigger,1,0)));
        assertEquals(1,flow.calls.size());
        assertEquals("1",scalar("SELECT count(*) FROM memory_block"));
        assertEquals("KNOWN",scalar("SELECT state FROM memory_call WHERE job_id='"+pending.get().job()+"'"));
    }

    @Test void selectedOrdinary() throws Exception {
        assertTrue(flow.policy.select(UUID.randomUUID(),ROOT,1).isEmpty());
        flow.accept(DerivedSupportTest.RAW);
        assertTrue(flow.base.grants(flow.clock).certify(OWNER,flow.trigger,"preference",
            java.util.Set.of(com.jellyai.evidence.RecallGrants.Purpose.RECENT_RECALL)));
        var pending=flow.policy.select(UUID.randomUUID(),flow.trigger,1);
        assertTrue(pending.isPresent(),"reuse ordinary root");
        flow.tick("preference",()->{},r->assertTrue(flow.policy.cancel(pending.get().job())));
        assertEquals(1,flow.calls.size());
        assertEquals("1",scalar("SELECT count(*) FROM memory_block"));
        assertEquals("ACTIVE",scalar("SELECT state FROM evidence WHERE id='"+flow.trigger+"'"));
        assertEquals("KNOWN",scalar("SELECT state FROM memory_call WHERE job_id='"+pending.get().job()+"'"));
    }

    @Test void visibleOnlyAfterCommit() throws Exception {
        flow.trigger=ROOT;
        var job=flow.policy.remember(UUID.randomUUID(),DerivedSupportTest.RAW).orElseThrow().job();
        var jobs=new com.jellyai.memory.MemoryJobs(org.springframework.jdbc.core.simple.JdbcClient.create(flow.base.ds()));
        assertTrue(jobs.get(OWNER,job).blockIds().isEmpty());
        flow.tick("preference",()->{},r->{});
        assertFalse(flow.policy.cancel(job));
        assertEquals(1,jobs.get(OWNER,job).blockIds().size());
    }

    @Test void coreWithLimits() throws Exception {
        flow.policy.flags(UUID.randomUUID(),flow.block,1,true,true).orElseThrow();
        assertTrue(flow.base.compose(flow.clock,UUID.randomUUID(),DerivedSupportTest.QUERY).units().isEmpty());
        flow.policy.settings(UUID.randomUUID(),2,true,true).orElseThrow();
        assertTrue(flow.base.compose(flow.clock,UUID.randomUUID(),"What is the weather?").units().isEmpty());
        var units=flow.base.compose(flow.clock,UUID.randomUUID(),DerivedSupportTest.QUERY).units();
        assertEquals(1,units.size(),"eligible pinned Core survives");
        assertEquals(flow.block,units.getFirst().block());
        assertEquals(0,units.getFirst().priority());
        var envelope=new com.jellyai.context.SyntheticContext.Envelope(
            "{\"input\":\""+"x".repeat(11980)+"\"}",11992,"v","hash");
        assertTrue(com.jellyai.context.RecallPacking.pack(envelope,units).units().isEmpty());
        sql("UPDATE recall_grant SET enabled=false");
        assertTrue(flow.base.compose(flow.clock,UUID.randomUUID(),DerivedSupportTest.QUERY).units().isEmpty());
    }

    @Test void selectedCutoff() throws Exception {
        grantSensitive();
        flow.clock.advance(30*86400);
        assertTrue(flow.policy.select(UUID.randomUUID(),flow.trigger,1).isEmpty());
        assertEquals("0",scalar("SELECT count(*) FROM memory_job WHERE kind='EXPLICIT'"));
    }

    private UUID ordinarySource() throws Exception {
        flow.trigger=flow.base.append(DerivedSupportTest.RAW,flow.clock.instant());
        assertTrue(flow.base.grants(flow.clock).certify(OWNER,flow.trigger,"preference",
            java.util.Set.of(com.jellyai.evidence.RecallGrants.Purpose.DERIVED_RECALL)));
        return flow.trigger;
    }

    @Test void explicitNeverInheritsRecall() throws Exception {
        flow.policy.settings(UUID.randomUUID(),2,false,true).orElseThrow();
        var root=ordinarySource();
        flow.policy.select(UUID.randomUUID(),root,1).orElseThrow();
        flow.tick("preference",()->{},r->{});
        assertEquals("1",scalar("SELECT count(*) FROM memory_block WHERE source_id='"+root+"'"));
        sql("UPDATE recall_grant SET enabled=false WHERE source_id='"+ROOT+"'");
        var receipt=flow.base.store(flow.clock).accept(OWNER,UUID.randomUUID(),DerivedSupportTest.QUERY).receipt();
        var lifecycle=flow.base.lifecycle(flow.clock);
        var dispatch=lifecycle.prepareWorker(lifecycle.claim(receipt.attemptId()).orElseThrow()).orElseThrow();
        var task=new java.util.concurrent.FutureTask<>(()->new com.jellyai.gateway.OfflineGateway(flow.clock,"recall-proof",0)
            .generate(dispatch.envelope(),dispatch.deadline(),()->false));
        assertTrue(lifecycle.initiate(dispatch,task));
        assertEquals("Mock recall: NONE.",task.get(5,java.util.concurrent.TimeUnit.SECONDS).text());
    }

    @Test void afterAutoSkip() throws Exception {
        var root=ordinarySource();
        flow.tick("preference",()->{},r->fail());
        assertEquals("SKIP",scalar("SELECT processing_outcome FROM evidence WHERE id='"+root+"'"));
        flow.policy.settings(UUID.randomUUID(),2,false,false).orElseThrow();
        var accepted=flow.policy.select(UUID.randomUUID(),root,1);
        assertTrue(accepted.isPresent(),"settled SKIP still eligible");
        flow.tick("preference",()->{},r->{});
        assertEquals("1",scalar("SELECT count(*) FROM memory_block WHERE source_id='"+root+"'"));
        assertEquals("2",scalar("SELECT count(*) FROM evidence"));
        assertEquals("2",scalar("SELECT synthesis_cursor FROM settings"));
        assertEquals("COMPLETED|SKIP",scalar("SELECT state||'|'||outcome FROM memory_job WHERE source_id='"+root+"' AND kind='AUTO'"));
        assertTrue(flow.policy.select(UUID.randomUUID(),root,1).isEmpty());
    }

    @Test void cancelInterrupted() throws Exception {
        flow.policy.settings(UUID.randomUUID(),2,false,false).orElseThrow();
        flow.trigger=ROOT;
        var job=flow.policy.remember(UUID.randomUUID(),DerivedSupportTest.RAW).orElseThrow().job();
        var snapshot=new java.util.concurrent.atomic.AtomicReference<String>();
        String call=" FROM memory_call WHERE job_id='"+job+"'";
        flow.tick("preference",()->{},r->{
            assertTrue(flow.policy.cancel(job));
            try {
                flow.tick("preference",()->{},ignored->fail("redispatch"));
                snapshot.set(scalar("SELECT state||'|'||charged_bytes"+call)+"|"+scalar("SELECT sum(reserved_bytes) FROM memory_usage_day"));
            } catch(Exception e){ throw new IllegalStateException(e); }
        });
        assertEquals("CONSERVATIVE|10000|0",snapshot.get());
        assertEquals("KNOWN",scalar("SELECT state"+call));
        assertEquals("1",scalar("SELECT count(*)"+call));
        assertEquals("1",scalar("SELECT count(*) FROM memory_block"));
        assertEquals(scalar("SELECT sum(charged_bytes) FROM memory_call"),scalar("SELECT sum(charged_bytes) FROM memory_usage_day"));
        assertEquals(1,flow.calls.size());
    }

    @Test void replayVisibility() throws Exception {
        grantSensitive();
        var key=UUID.randomUUID();
        var receipt=flow.policy.select(key,flow.trigger,1);
        assertTrue(receipt.isPresent());
        flow.policy.apply(UUID.randomUUID(),com.jellyai.account.PolicyActions.Action.REVOKE,null,
            new com.jellyai.account.PolicyActions.Target(flow.trigger,1,0));
        assertEquals(receipt,flow.policy.select(key,flow.trigger,1));
        sql("UPDATE evidence SET metadata_visible=false WHERE id='"+flow.trigger+"'");
        assertTrue(flow.policy.select(key,flow.trigger,1).isEmpty(),"hidden receipt");
        assertEquals("1",scalar("SELECT count(*) FROM memory_job WHERE kind='EXPLICIT'"));
    }

    @Test void purgedNewTextReplay() throws Exception {
        var key=UUID.randomUUID();
        assertTrue(flow.policy.remember(key,DerivedSupportTest.RAW).isPresent());
        sql("UPDATE evidence SET state='PURGED',text=NULL WHERE kind='USER_EXPLICIT_TEXT'");
        assertTrue(flow.policy.remember(key,DerivedSupportTest.RAW).isEmpty());
        assertEquals("2",scalar("SELECT count(*) FROM evidence"));
    }

    @Test void afterAutoNoop() throws Exception {
        flow.accept(DerivedSupportTest.RAW);
        assertTrue(flow.base.grants(flow.clock).certify(OWNER,flow.trigger,"preference",
            java.util.Set.of(com.jellyai.evidence.RecallGrants.Purpose.DERIVED_RECALL)));
        flow.mock=new com.jellyai.gateway.OfflineMemory("noop");
        flow.tick("preference",()->{},r->{});
        assertEquals("NOOP",scalar("SELECT processing_outcome FROM evidence WHERE source_seq=2"));
        flow.mock=new com.jellyai.gateway.OfflineMemory("success");
        assertTrue(flow.policy.select(UUID.randomUUID(),flow.trigger,1).isPresent());
        flow.tick("preference",()->{},r->{});
        assertEquals("NOOP",scalar("SELECT processing_outcome FROM evidence WHERE source_seq=2"));
        assertEquals("1",scalar("SELECT count(*) FROM memory_block WHERE source_id='"+flow.trigger+"'"));
    }

    @Test void interruptedBeforeSettlement() throws Exception {
        flow.policy.settings(UUID.randomUUID(),2,false,false).orElseThrow();
        flow.trigger=ROOT;
        var job=flow.policy.remember(UUID.randomUUID(),DerivedSupportTest.RAW).orElseThrow().job();
        var stopped=new java.util.concurrent.atomic.AtomicBoolean();
        var ds=flow.base.observeSql((statement,after)->{
            if(stopped.get() && !after && statement.startsWith("SELECT day_utc FROM memory_call"))
                throw new IllegalStateException("worker interrupted");
        },ignored->{});
        var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);
        var engine=new com.jellyai.memory.MemoryEngine(j,
            new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),
            new com.jellyai.account.OwnerPolicies(j),flow.fence,
            new com.jellyai.memory.SyntheticMemoryFixtures(OWNER+":"+ROOT+":preference"),
            (request,end,cancelled)->{
                assertTrue(flow.policy.cancel(job));
                stopped.set(true);
                throw new IllegalStateException("lost reply");
            },flow.clock);
        assertEquals("worker interrupted",assertThrows(IllegalStateException.class,engine::tick).getMessage());
        flow.clock.advance(100);
        flow.tick("preference",()->{},r->fail());
        assertTrue(flow.policy.cancel(job));
        assertTrue(flow.calls.isEmpty());
        assertEquals("CONSERVATIVE|10000",scalar("SELECT state||'|'||charged_bytes FROM memory_call WHERE job_id='"+job+"'"));
        assertEquals("0",scalar("SELECT sum(reserved_bytes) FROM memory_usage_day"));
        assertEquals(scalar("SELECT sum(charged_bytes) FROM memory_call"),scalar("SELECT sum(charged_bytes) FROM memory_usage_day"));
        assertEquals("1",scalar("SELECT count(*) FROM memory_block"));
    }

    @Test @Order(Integer.MAX_VALUE) void foreignReceipt() throws Exception {
        var root=ordinarySource();
        UUID key=UUID.randomUUID();
        assertTrue(flow.policy.select(key,root,1).isPresent());
        var j=org.springframework.jdbc.core.simple.JdbcClient.create(flow.base.ds());
        var accounts=new com.jellyai.account.Accounts(j);
        UUID second=accounts.createOwner("explicit-b","explicit-b",UUID.randomUUID().toString());
        j.sql("UPDATE account SET status='DISABLED' WHERE id=?").param(OWNER).update();
        var other=com.jellyai.account.FixturePolicy.open(flow.base.ds(),flow.fence,flow.clock);
        assertTrue(other.select(key,root,1).isEmpty());
        assertEquals(0,j.sql("SELECT count(*) FROM memory_job WHERE owner=?").param(second).query(Integer.class).single());
        assertEquals("1",scalar("SELECT count(*) FROM memory_job WHERE kind='EXPLICIT'"));
    }
}
