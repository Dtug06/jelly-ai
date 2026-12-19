package com.jellyai;

import com.jellyai.context.RecallCatalog;
import com.jellyai.account.*;
import com.jellyai.account.PolicyActions.Target;
import static com.jellyai.account.PolicyActions.Action.*;
import static com.jellyai.account.PolicyActions.Use.*;
import com.jellyai.conversation.Timelines;
import com.jellyai.evidence.RecallGrants.Purpose;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.simple.JdbcClient;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL", matches=".+")
class PolicyConsentTest {
    static final String A = "[S201] My fictional Orchid health marker is amber.";
    static final String QUERY = "[S201] What are my fictional Orchid details?";
    final S104PostgresTest base = new S104PostgresTest();
    final MutableClock clock = new MutableClock();

    private String policyState() throws Exception {
        var state = new StringBuilder();
        for (var table : java.util.List.of("settings","durable_memory_consent","policy_use",
                "policy_receipt","recall_grant","recall_attestation","attempt")) {
            state.append(scalar("SELECT md5(COALESCE(string_agg(to_jsonb(t)::text,',' ORDER BY to_jsonb(t)::text),'')) FROM "+table+" t"));
        }
        return state.toString();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value=PolicyActions.Action.class,names={"DENY","REVOKE"})
    void ordinaryRootOutsideSensitiveManagement(PolicyActions.Action action) throws Exception {
        sql("UPDATE message SET content='I prefer diagrams before code.'; UPDATE attempt SET status='CANCELLED',finished_at=now()");
        assertTrue(base.grants(clock).certify(OWNER,ROOT,"preference",Set.of(Purpose.RECENT_RECALL)));
        var p = FixturePolicy.open(base.ds(),shared,clock);
        String before = policyState();
        assertThrows(IllegalStateException.class, () ->
                p.apply(UUID.randomUUID(),action,null,new Target(ROOT,0,0)));
        assertEquals(before,policyState());
        assertEquals(ROOT,base.compose(clock,UUID.randomUUID(),"How should you explain code to me?")
                .units().getFirst().root().id());
        UUID turn = UUID.fromString(scalar("SELECT id FROM turn"));
        assertTrue(base.store(clock).retry(OWNER,turn,UUID.randomUUID()).created());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value=PolicyActions.Action.class,names={"DENY","REVOKE"})
    void rejectMixedManagement(PolicyActions.Action action) throws Exception {
        var p = FixturePolicy.open(base.ds(),shared,clock);
        assertTrue(p.attest(ROOT,"S201-A"));
        var ordinary = base.append("I prefer diagrams before code.",clock.instant());
        assertTrue(base.grants(clock).certify(OWNER,ordinary,"preference",Set.of(Purpose.RECENT_RECALL)));
        String before = policyState();
        assertThrows(IllegalStateException.class, () -> p.apply(UUID.randomUUID(),action,null,
                new Target(ROOT,0,0),new Target(ordinary,0,0)));
        assertEquals(before,policyState());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value=PolicyActions.Action.class,names={"DENY","REVOKE"})
    void staleSensitiveRestrictionAndReplay(PolicyActions.Action action) throws Exception {
        var p = FixturePolicy.open(base.ds(),shared,clock);
        assertTrue(p.attest(ROOT,"S201-A"));
        UUID original = UUID.randomUUID();
        var initial = new Target(ROOT,0,0);
        var past = p.apply(original,GRANT,null,initial);
        p.apply(UUID.randomUUID(),ISSUE,RECENT_RECALL,new Target(ROOT,1,0));
        var ordinary = base.append("I prefer diagrams before code.",clock.instant());
        assertTrue(base.grants(clock).certify(OWNER,ordinary,"preference",Set.of(Purpose.RECENT_RECALL)));
        sql("UPDATE evidence SET eligibility_revision=eligibility_revision+1 WHERE id='"+ROOT+"'");
        clock.advance(31*86400);
        var reads = new java.util.concurrent.atomic.AtomicInteger();
        var observed = base.observeSql((q,after) -> {
            if (!after && q.startsWith("SELECT content FROM message")) reads.incrementAndGet();
        });
        var restricted = FixturePolicy.open(observed,shared,clock);
        UUID key = UUID.randomUUID();
        var target = new Target(ROOT,1,0);
        var receipt = restricted.apply(key,action,null,target);
        assertTrue(receipt.changed());
        assertEquals(receipt,restricted.apply(key,action,null,target));
        assertEquals(past,restricted.apply(original,GRANT,null,initial));
        assertEquals("false|2",scalar("SELECT enabled||'|'||revision FROM policy_use"));
        assertEquals("true|1",scalar("SELECT enabled||'|'||revision FROM recall_grant"));
        assertEquals("true|2",scalar("SELECT retry_blocked||'|'||revision FROM durable_memory_consent"));
        assertThrows(IllegalStateException.class, () -> restricted.apply(UUID.randomUUID(),GRANT,null,new Target(ROOT,2,0)));
        assertEquals(0,reads.get());
    }

    @BeforeAll static void prepare() throws Exception { fixture(); }

    @BeforeEach void seed() throws Exception {
        sql("UPDATE settings SET version=1; UPDATE evidence SET auto_allowed_at_ingest=false");
        sql("DELETE FROM policy_use; DELETE FROM durable_memory_consent; DELETE FROM policy_receipt");
        base.reset();
        sql("UPDATE settings SET recall_enabled=true; UPDATE message SET content='" + A + "'");
        sql("""
            INSERT INTO attempt(id,owner,timeline,turn_id,ordinal,status,epoch,identity_version,
                                identity_hash,created_at,deadline_at)
            SELECT gen_random_uuid(),owner,timeline,id,1,'QUEUED',1,'fixture',repeat('a',64),
                   now(),now()+interval '1 minute' FROM turn
            """);
    }

    @Test void settingsReplay() throws Exception {
        var policy = FixturePolicy.open(base.ds(), new OwnerFence(), clock);
        UUID key = UUID.randomUUID();
        var changed = policy.settings(key, 1, true, false);
        assertTrue(changed.isPresent(), "Expected one durable settings receipt");
        assertEquals(2, changed.get().epoch());
        assertEquals(changed, policy.settings(key, 1, true, false));
        assertThrows(IllegalStateException.class, () -> policy.settings(key, 1, true, true));
        assertTrue(policy.attest(ROOT,"S201-A"));
        assertEquals("IDEMPOTENCY_CONFLICT",assertThrows(IllegalStateException.class,
                () -> policy.apply(key, DENY, null, new Target(ROOT,0,0))).getMessage());
        assertThrows(IllegalStateException.class, () -> policy.settings(UUID.randomUUID(), 1, false, true));
        assertFalse(policy.settings(UUID.randomUUID(), 2, true, false).orElseThrow().changed());
        assertEquals("true|false|2|2",scalar("SELECT auto_enabled||'|'||recall_enabled||'|'||version||'|'||epoch FROM settings"));
        assertEquals("2",scalar("SELECT count(*) FROM policy_receipt"));
    }

    @Test void batchAndReplay() throws Exception {
        var policy = FixturePolicy.open(base.ds(), new OwnerFence(), clock);
        UUID b = base.append("[S201] My fictional Orchid care preference is quiet reminders.",clock.instant());
        assertTrue(policy.attest(ROOT,"S201-A"));
        assertTrue(policy.attest(b,"S201-B"));
        var a = new Target(ROOT,0,0);
        var other = new Target(b,0,0);
        UUID key = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> policy.apply(key,GRANT,null,a,a));
        assertThrows(IllegalStateException.class, () -> policy.apply(key,GRANT,null,a,new Target(b,1,0)));
        assertEquals("0",scalar("SELECT count(*) FROM durable_memory_consent"));
        assertEquals("0",scalar("SELECT count(*) FROM policy_receipt"));
        var receipt = policy.apply(key,GRANT,null,other,a);
        assertEquals(2,receipt.epoch());
        assertEquals(receipt,policy.apply(key,GRANT,null,a,other));
        assertThrows(IllegalStateException.class, () -> policy.apply(key,DENY,null,a,other));
        sql("UPDATE evidence SET state='SUPPRESSED' WHERE id='"+b+"'");
        assertThrows(IllegalStateException.class, () -> policy.apply(key,GRANT,null,a,other));
        assertEquals("2",scalar("SELECT epoch FROM settings"));
    }

    @Test void purposeIsolation() throws Exception {
        var policy = FixturePolicy.open(base.ds(), new OwnerFence(), clock);
        assertTrue(policy.attest(ROOT,"S201-A"));
        policy.apply(UUID.randomUUID(),GRANT,null,new Target(ROOT,0,0));
        var t = new Target(ROOT,1,0);
        policy.apply(UUID.randomUUID(),ISSUE,RECENT_RECALL,t);
        policy.apply(UUID.randomUUID(),ISSUE,DERIVED_RECALL,t);
        policy.apply(UUID.randomUUID(),WITHDRAW,DERIVED_RECALL,new Target(ROOT,1,1));
        assertEquals(A,base.compose(clock,UUID.randomUUID(),QUERY).units().getFirst().text());
        clock.advance(30*86400);
        assertTrue(base.compose(clock,UUID.randomUUID(),QUERY).units().isEmpty());
        assertThrows(IllegalStateException.class, () ->
                policy.apply(UUID.randomUUID(),ISSUE,RECENT_RECALL,new Target(ROOT,1,1)));
        policy.apply(UUID.randomUUID(),ISSUE,DERIVED_RECALL,new Target(ROOT,1,2));
        assertEquals("3",scalar("SELECT revision FROM policy_use WHERE purpose='DERIVED_RECALL'"));
    }

    @Test void deniedRetryStaysBlockedAfterRegrant() throws Exception {
        var policy = FixturePolicy.open(base.ds(), new OwnerFence(), clock);
        assertTrue(policy.attest(ROOT,"S201-A"));
        policy.apply(UUID.randomUUID(),DENY,null,new Target(ROOT,0,0));
        policy.apply(UUID.randomUUID(),GRANT,null,new Target(ROOT,1,0));
        sql("UPDATE attempt SET status='CANCELLED',finished_at=now()");
        var store = base.store(clock);
        UUID turn = UUID.fromString(scalar("SELECT id FROM turn"));
        assertThrows(com.jellyai.conversation.ConversationFault.class,
                () -> store.retry(OWNER,turn,UUID.randomUUID()));
        assertEquals("1",scalar("SELECT count(*) FROM attempt"));
    }

    private final OwnerFence shared = new OwnerFence();
    private final String claim = "Fictional Orchid health marker: amber.";

    private UUID ingestA() throws Exception {
        sql("UPDATE attempt SET status='CANCELLED',finished_at=now()");
        var policy = FixturePolicy.open(base.ds(),shared,clock);
        policy.settings(UUID.randomUUID(),1,true,false).orElseThrow();
        var receipt = base.store(clock).accept(OWNER,UUID.randomUUID(),A).receipt();
        var root = UUID.fromString(scalar("SELECT id FROM evidence WHERE message_id='"+receipt.userMessageId()+"'"));
        assertTrue(policy.attest(root,"S201-A"));
        policy.apply(UUID.randomUUID(),GRANT,null,new Target(root,0,0));
        policy.apply(UUID.randomUUID(),ISSUE,AUTO_SYNTHESIS,new Target(root,1,0));
        return root;
    }

    private void synthesize(com.jellyai.gateway.MemoryGateway gateway) {
        var ds = base.ds();
        var j = JdbcClient.create(ds);
        var engine = new com.jellyai.memory.MemoryEngine(j,
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),
                new OwnerPolicies(j),shared,new com.jellyai.memory.SyntheticMemoryFixtures(""),gateway,clock);
        engine.tick();
        engine.tick();
    }

    @Test void agedDerivedAndRecentReachGateway() throws Exception {
        UUID a = ingestA();
        synthesize(new com.jellyai.gateway.OfflineMemory("success"));
        assertEquals("1",scalar("SELECT count(*) FROM memory_block"),"Exact A must synthesize with recall off");
        assertEquals(claim,scalar("SELECT text FROM memory_block"));
        assertEquals(a.toString(),scalar("SELECT COALESCE(min(source_id::text),'missing') FROM memory_plan_root"),
                "The ordinary worker must record its exact plan support");
        assertEquals("2",scalar("SELECT synthesis_cursor FROM settings"));
        clock.advance(31*86400);
        var reads = new java.util.concurrent.atomic.AtomicInteger();
        var observed = base.observeSql((sql,after) -> {
            if (!after && sql.startsWith("SELECT content FROM message")) reads.incrementAndGet();
        });
        var policy = FixturePolicy.open(observed,shared,clock);
        policy.apply(UUID.randomUUID(),ISSUE,DERIVED_RECALL,new Target(a,1,0));
        policy.apply(UUID.randomUUID(),REVOKE,null,new Target(a,1,0));
        policy.apply(UUID.randomUUID(),GRANT,null,new Target(a,2,0));
        policy.apply(UUID.randomUUID(),ISSUE,DERIVED_RECALL,new Target(a,3,2));
        assertEquals(0,reads.get(),"Old authority requires metadata only");
        policy.settings(UUID.randomUUID(),2,false,true).orElseThrow();
        sql("UPDATE attempt SET status='CANCELLED',finished_at=now()");
        String bText = "[S201] My fictional Orchid care preference is quiet reminders.";
        UUID b = base.append(bText,clock.instant());
        assertTrue(policy.attest(b,"S201-B"));
        assertEquals(1,reads.get(),"Counter must witness the recent attestation");
        policy.apply(UUID.randomUUID(),GRANT,null,new Target(b,0,0));
        policy.apply(UUID.randomUUID(),ISSUE,RECENT_RECALL,new Target(b,1,0));
        var receipt = base.store(clock).accept(OWNER,UUID.randomUUID(),QUERY).receipt();
        var lifecycle = base.lifecycle(clock,observed,shared);
        var dispatch = lifecycle.prepareWorker(lifecycle.claim(receipt.attemptId()).orElseThrow()).orElseThrow();
        var json = dispatch.envelope().serialized();
        assertTrue(json.contains(claim) && json.contains(bText));
        assertFalse(json.contains(A));
        var result = base.handedOff(new Work(lifecycle,dispatch,b,receipt.turnId()),clock);
        assertTrue(lifecycle.finish(dispatch,result,1));
        assertEquals("2",scalar("SELECT synthesis_cursor FROM settings"));
    }

    @Test void revokeDuringSynthesis() throws Exception {
        UUID a = ingestA();
        var policy = FixturePolicy.open(base.ds(),shared,clock);
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        synthesize((request,deadline,cancelled) -> {
            calls.incrementAndGet();
            assertTrue(request.json().contains(A));
            policy.apply(UUID.randomUUID(),REVOKE,null,new Target(a,1,0));
            return new com.jellyai.gateway.OfflineMemory("success").synthesize(request,deadline,cancelled);
        });
        assertEquals(1,calls.get());
        assertEquals("REVOKED",scalar("SELECT decision FROM durable_memory_consent"));
        assertEquals("0",scalar("SELECT count(*) FROM memory_block"));
    }

    @Test void replayCannotRestoreRevokedUse() throws Exception {
        var fence = new OwnerFence();
        var policy = FixturePolicy.open(base.ds(), fence, clock);
        assertFalse(policy.attest(ROOT, "S201-B"));
        assertTrue(policy.attest(ROOT, "S201-A"), "Only exact A may be attested");
        var grant = policy.apply(UUID.randomUUID(), GRANT, null, new Target(ROOT, 0, 0));
        assertEquals(2, grant.epoch());
        assertTrue(base.compose(clock, UUID.randomUUID(), QUERY).units().isEmpty());
        UUID key = UUID.randomUUID();
        var target = new Target(ROOT, 1, 0);
        var receipt = policy.apply(key, ISSUE, RECENT_RECALL, target);
        assertEquals(3, receipt.epoch());
        assertEquals(A, base.compose(clock, UUID.randomUUID(), QUERY).units().getFirst().text());
        policy.apply(UUID.randomUUID(), REVOKE, null, target);
        var process = new ProcessBuilder(java.nio.file.Path.of(System.getProperty("java.home"),"bin","java").toString(),
                "-cp", System.getProperty("java.class.path"), RestartRead.class.getName(),
                System.getenv("JELLY_TEST_FIXTURE_ID")).inheritIO().start();
        try {
            assertTrue(process.waitFor(25, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(0, process.exitValue(), "Clean JVM must see revoked scope and retained history");
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
        var restart = FixturePolicy.open(base.ds(), fence, clock);
        assertEquals(receipt, restart.apply(key, ISSUE, RECENT_RECALL, target));
        assertTrue(base.compose(clock, UUID.randomUUID(), QUERY).units().isEmpty());
        assertEquals("4", scalar("SELECT epoch FROM settings"));
        restart.apply(UUID.randomUUID(), GRANT, null, new Target(ROOT, 2, 0));
        assertTrue(base.compose(clock, UUID.randomUUID(), QUERY).units().isEmpty());
        restart.apply(UUID.randomUUID(), ISSUE, RECENT_RECALL, new Target(ROOT, 3, 2));
        assertEquals(A, base.compose(clock, UUID.randomUUID(), QUERY).units().getFirst().text());
        assertEquals("t", scalar("SELECT retry_blocked FROM durable_memory_consent"));
    }

    /** Read-only witness in a fresh JVM against the same guarded, still-running fixture. */
    public static class RestartRead {
        public static void main(String[] args) throws Exception {
            assertEquals(System.getenv("JELLY_TEST_FIXTURE_ID"),args[0]);
            url=System.getenv("JELLY_TEST_DB_URL");
            assertTrue(url.matches("jdbc:postgresql://127[.]0[.]0[.]1:55441/jelly_fixture_[a-f0-9]{32}"));
            user=System.getenv("JELLY_TEST_DB_USER");
            password=System.getenv("JELLY_TEST_DB_PASSWORD");
            var restarted = new S104PostgresTest();
            assertEquals("REVOKED",scalar("SELECT decision FROM durable_memory_consent"));
            assertTrue(restarted.compose(new MutableClock(),UUID.randomUUID(),QUERY).units().isEmpty());
            assertEquals(A,new Timelines(JdbcClient.create(restarted.ds())).history(OWNER,10,null).items().getFirst().text());
        }
    }

    @Test void absentConsentKeepsHistoryOnly() {
        var history = new Timelines(JdbcClient.create(base.ds())).history(OWNER, 10, null);
        assertEquals(A, history.items().getFirst().text());
        assertFalse(base.grants(clock).certify(OWNER, ROOT, "S201-A", Set.of(Purpose.RECENT_RECALL)));
        assertTrue(base.compose(clock, UUID.randomUUID(), QUERY).units().isEmpty());
        assertEquals(Set.of("orchid"), RecallCatalog.match(QUERY).topics(),
                "The exact query must reach policy selection even when no source qualifies");
        assertTrue(RecallCatalog.match(QUERY + " ").topics().isEmpty());
    }

    @Test void consentAloneNeverGrantsRecall() throws Exception {
        assertEquals("t", scalar("SELECT to_regclass('durable_memory_consent') IS NOT NULL"),
                "Consent must survive restart independently of purpose grants");
        assertEquals("0", scalar("SELECT count(*) FROM durable_memory_consent"));
        assertEquals("0", scalar("SELECT count(*) FROM policy_use"));
        assertEquals("0", scalar("SELECT count(*) FROM policy_receipt"));
        assertEquals(A, scalar("SELECT content FROM message"));
        assertThrows(java.sql.SQLException.class, () -> sql(
                "INSERT INTO durable_memory_consent VALUES ('" + OWNER + "','" + ROOT + "','GRANTED',0,false)"));
        assertTrue(base.compose(clock, UUID.randomUUID(), QUERY).units().isEmpty());
    }
    @Test void concurrentDuplicateAndChangedRequest() throws Exception {
        var p = FixturePolicy.open(base.ds(),shared,clock);
        assertTrue(p.attest(ROOT,"S201-A"));
        var t = new Target(ROOT,0,0);
        UUID key = UUID.randomUUID();
        var start = new java.util.concurrent.CyclicBarrier(2);
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            java.util.concurrent.Callable<PolicyActions.Receipt> send = () -> {
                start.await(5,java.util.concurrent.TimeUnit.SECONDS);
                return p.apply(key,GRANT,null,t);
            };
            var first = pool.submit(send);
            var second = pool.submit(send);
            assertEquals(first.get(),second.get());
            assertEquals("2",scalar("SELECT epoch FROM settings"));
            UUID next = UUID.randomUUID();
            var replies = new java.util.ArrayList<java.util.concurrent.Future<String>>();
            for (var action : java.util.List.of(REVOKE,DENY)) replies.add(pool.submit(() -> {
                start.await(5,java.util.concurrent.TimeUnit.SECONDS);
                try { return p.apply(next,action,null,new Target(ROOT,1,0)).operation(); }
                catch (IllegalStateException ex) { return ex.getMessage(); }
            }));
            var outcomes = Set.of(replies.getFirst().get(),replies.getLast().get());
            assertTrue(outcomes.contains("IDEMPOTENCY_CONFLICT"));
            assertEquals("3",scalar("SELECT epoch FROM settings"));
            assertEquals("2",scalar("SELECT count(*) FROM policy_receipt"));
        }
    }

    @Test void negativeCatalogAndStaleMetadata() throws Exception {
        var p = FixturePolicy.open(base.ds(),shared,clock);
        var catalog = tools.jackson.databind.json.JsonMapper.builder().build()
                .readTree(new java.io.File("../docs/tasks/fixtures/s201-policy-v1.json"));
        for (var row : catalog.get("cases")) {
            if (!row.get("id").asString().startsWith("S201-N")) continue;
            var root = base.append(row.get("body").asString(),clock.instant());
            assertFalse(p.attest(root,row.get("id").asString()));
            assertFalse(p.attest(root,"S201-A"));
            assertThrows(IllegalStateException.class, () -> p.apply(UUID.randomUUID(),GRANT,null,new Target(root,0,0)));
        }
        assertFalse(p.attest(base.append(A,clock.instant().plusSeconds(1)),"S201-A"));
        assertFalse(p.attest(base.append(A,clock.instant().minusSeconds(30*86400)),"S201-A"));
        assertTrue(p.attest(ROOT,"S201-A"));
        p.apply(UUID.randomUUID(),GRANT,null,new Target(ROOT,0,0));
        p.apply(UUID.randomUUID(),ISSUE,RECENT_RECALL,new Target(ROOT,1,0));
        sql("UPDATE evidence SET eligibility_revision=eligibility_revision+1 WHERE id='"+ROOT+"'");
        assertTrue(base.compose(clock,UUID.randomUUID(),QUERY).units().isEmpty());
        assertThrows(IllegalStateException.class, () ->
                p.apply(UUID.randomUUID(),ISSUE,DERIVED_RECALL,new Target(ROOT,1,0)));
    }

    private Work admitted(PolicyActions p) throws Exception {
        assertTrue(p.attest(ROOT,"S201-A"));
        p.apply(UUID.randomUUID(),GRANT,null,new Target(ROOT,0,0));
        p.apply(UUID.randomUUID(),ISSUE,RECENT_RECALL,new Target(ROOT,1,0));
        sql("UPDATE attempt SET status='CANCELLED',finished_at=now()");
        var receipt = base.store(clock).accept(OWNER,UUID.randomUUID(),QUERY).receipt();
        var life = base.lifecycle(clock,base.ds(),shared);
        var dispatch = life.prepareWorker(life.claim(receipt.attemptId()).orElseThrow()).orElseThrow();
        assertTrue(dispatch.envelope().serialized().contains(A));
        return new Work(life,dispatch,ROOT,receipt.turnId());
    }

    @Test void beforeConversationHandoff() throws Exception {
        var p = FixturePolicy.open(base.ds(),shared,clock);
        var w = admitted(p);
        p.apply(UUID.randomUUID(),REVOKE,null,new Target(ROOT,1,0));
        var task = new java.util.concurrent.FutureTask<Void>(() -> fail("stale recall"));
        assertFalse(w.lifecycle().initiate(w.dispatch(),task));
        assertFalse(task.isDone());
        assertEquals("RELEASED|0",scalar("SELECT reservation_state||'|'||charged_units FROM attempt WHERE ordinal=1 AND turn_id='"+w.turn()+"'"));
    }

    @Test void duringConversationHandoff() throws Exception {
        var p = FixturePolicy.open(base.ds(),shared,clock);
        var w = admitted(p);
        var task = new java.util.concurrent.FutureTask<com.jellyai.gateway.ModelGateway.Result>(() -> {
            p.apply(UUID.randomUUID(),REVOKE,null,new Target(ROOT,1,0));
            return new com.jellyai.gateway.OfflineGateway(clock,"success",0)
                    .generate(w.dispatch().envelope(),w.dispatch().deadline(),()->false);
        });
        assertTrue(w.lifecycle().initiate(w.dispatch(),task));
        var result = task.get(5,java.util.concurrent.TimeUnit.SECONDS);
        assertFalse(w.lifecycle().finish(w.dispatch(),result,1));
        assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
        assertEquals("SETTLED_KNOWN",scalar("SELECT reservation_state FROM attempt WHERE turn_id='"+w.turn()+"'"));
    }

    @Test void beforeSynthesisHandoff() throws Exception {
        var root = ingestA();
        var policy = FixturePolicy.open(base.ds(),shared,clock);
        var fired = new java.util.concurrent.atomic.AtomicBoolean();
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var reserved = new java.util.concurrent.atomic.AtomicBoolean();
        var ds = base.observeSql((statement,after) -> {
            if (after && statement.startsWith("INSERT INTO memory_call")) reserved.set(true);
            // Reentrant owner transition during post-commit timer reconciliation, before dispatch guard.
            if (reserved.get() && after && statement.startsWith("SELECT id,ordinal FROM memory_job")
                    && fired.compareAndSet(false,true))
                policy.apply(UUID.randomUUID(),REVOKE,null,new Target(root,1,0));
        });
        var jdbc = JdbcClient.create(ds);
        var engine = new com.jellyai.memory.MemoryEngine(jdbc,
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),
                new OwnerPolicies(jdbc),shared,new com.jellyai.memory.SyntheticMemoryFixtures(""),
                (r,d,c) -> { calls.incrementAndGet(); return null; },clock);
        engine.tick();
        engine.tick();
        assertTrue(fired.get());
        assertEquals(0,calls.get());
        assertEquals("RELEASED",scalar("SELECT state FROM memory_call"));
        assertEquals("0",scalar("SELECT count(*) FROM memory_block"));
    }

    @Test void noBackfillOrUnrelatedRevocation() throws Exception {
        var policy = FixturePolicy.open(base.ds(),shared,clock);
        assertTrue(policy.attest(ROOT,"S201-A"));
        var b = base.append("I prefer a short summary after examples.",clock.instant());
        assertTrue(base.grants(clock).certify(OWNER,b,"summary",Set.of(Purpose.RECENT_RECALL)));
        policy.settings(UUID.randomUUID(),1,true,true).orElseThrow();
        policy.apply(UUID.randomUUID(),GRANT,null,new Target(ROOT,0,0));
        var t = new Target(ROOT,1,0);
        assertThrows(IllegalStateException.class,()->policy.apply(UUID.randomUUID(),ISSUE,AUTO_SYNTHESIS,t));
        synthesize(new com.jellyai.gateway.OfflineMemory("success"));
        policy.apply(UUID.randomUUID(),REVOKE,null,t);
        assertEquals(1,base.compose(clock,UUID.randomUUID(),"How should you explain code to me?").units().size());
        assertEquals("2",scalar("SELECT synthesis_cursor FROM settings"));
        assertEquals("SKIP",scalar("SELECT processing_outcome FROM evidence WHERE id='"+ROOT+"'"));
        assertEquals("0",scalar("SELECT count(*) FROM memory_call"));
    }
}
