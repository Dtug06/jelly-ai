package com.jellyai;

import com.jellyai.account.*;
import com.jellyai.evidence.RecallGrants.Purpose;
import com.jellyai.gateway.*;
import com.jellyai.memory.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class DerivedSupportTest {
    static final String RAW = "I prefer diagrams before code.";
    static final String SWITCH = "Correction: show code before diagrams.";
    static final String QUOTED = "A fictional character says: Correction: show code before diagrams.";
    static final String UPDATED = "The user now reports preferring code before diagrams.";
    static final String QUERY = "How should you explain code to me?";
    final S104PostgresTest base = new S104PostgresTest();
    final MutableClock clock = new MutableClock();
    final OwnerFence fence = new OwnerFence();
    final List<MemoryGateway.Request> calls = new ArrayList<>();
    final AtomicInteger reads = new AtomicInteger();
    final List<UUID> bodyReads = new ArrayList<>();
    final AtomicInteger blockReads = new AtomicInteger();
    final List<String> proposals = new ArrayList<>();
    MemoryGateway mock = new OfflineMemory("success");
    UUID block, trigger;
    PolicyActions policy;

    @BeforeAll static void prepare() throws Exception { fixture(); }

    @BeforeEach void seed() throws Exception {
        base.reset();
        sql("UPDATE settings SET version=1; DELETE FROM policy_receipt");
        assertTrue(base.grants(clock).certify(OWNER,ROOT,"preference",Set.of(Purpose.DERIVED_RECALL)));
        base.blockA(clock);
        block = UUID.fromString(scalar("SELECT id FROM memory_block"));
        clock.advance(31*86400);
        policy = FixturePolicy.open(base.ds(),fence,clock);
        policy.settings(UUID.randomUUID(),1,true,false).orElseThrow();
    }

    void accept(String input) throws Exception {
        var receipt = base.store(clock).accept(OWNER,UUID.randomUUID(),input).receipt();
        trigger = UUID.fromString(scalar("SELECT id FROM evidence WHERE message_id='"+receipt.userMessageId()+"'"));
    }

    void enable() {
        var receipt = policy.support(UUID.randomUUID(),block,1,Set.of(ROOT),0,true);
        assertTrue(receipt.isPresent() && receipt.get().changed(),
                "Owner can separately authorize this exact rooted block for synthesis after raw cutoff");
    }

    void tick(String fixture, Runnable before, Consumer<MemoryGateway.Request> during) {
        var reserved = new AtomicBoolean();
        var observed = base.observeSql((statement,after) -> {
            if (!after && statement.startsWith("SELECT content FROM message")) reads.incrementAndGet();
            if (!after && statement.startsWith("SELECT text FROM memory_block")) blockReads.incrementAndGet();
            if (after && statement.startsWith("INSERT INTO memory_call")) reserved.set(true);
            if (after && statement.startsWith("SELECT id,ordinal FROM memory_job")
                    && reserved.compareAndSet(true,false)) before.run();
        },bodyReads::add);
        var j = JdbcClient.create(observed);
        new MemoryEngine(j,new DataSourceTransactionManager(observed),new OwnerPolicies(j),fence,
                new SyntheticMemoryFixtures(OWNER+":"+trigger+":"+fixture),(request,end,cancelled) -> {
                    calls.add(request);
                    during.accept(request);
                    var result = mock.synthesize(request,end,cancelled);
                    proposals.add(result.text());
                    return result;
                },clock).tick();
    }

    @Test void rejectStaleSupport() throws Exception {
        accept(RAW);
        enable();
        var fired = new AtomicBoolean();
        tick("preference",() -> {
            JdbcClient.create(base.ds()).sql("UPDATE memory_block SET version=version+1 WHERE id=?")
                    .param(block).update();
            fired.set(true);
        },r -> {});
        assertTrue(fired.get());
        assertTrue(calls.isEmpty(),"Changed supporting block after reserve must fence handoff");
        assertEquals("1",scalar("SELECT synthesis_cursor FROM settings"));
        assertEquals("RELEASED",scalar("SELECT state FROM memory_call WHERE job_id IN (SELECT id FROM memory_job WHERE source_seq=2)"));
    }

    @Test void exactSupportReachesMock() throws Exception {
        accept(RAW);
        enable();
        tick("preference",()->{},r->{});
        assertEquals(1,calls.size());
        var payload = tools.jackson.databind.json.JsonMapper.builder().build().readTree(calls.getFirst().json());
        assertEquals("DERIVED_SUPPORT",payload.path("support").path("kind").asString(""));
        assertEquals(MemoryPlan.CLAIM,payload.get("support").get("text").asString());
        assertEquals(ROOT.toString(),payload.get("support").get("roots").get(0).asString());
        assertEquals("2",scalar("SELECT count(*) FROM memory_plan_root WHERE block_id IN (SELECT id FROM memory_block WHERE source_id='"+trigger+"')"));
    }

    @Test void supportWithoutRawReread() throws Exception {
        accept("For tutorials, please keep that same explanation order.");
        enable();
        tick("tutorial-order",()->{},r->{});
        assertEquals(1,calls.size(),"A registered relational trigger must reach the typed mock");
        var request = calls.getFirst();
        assertNotNull(request.support(),"Relational trigger requires separately authorized diagram-order support");
        assertEquals("DERIVED_SUPPORT",request.support().kind());
        assertEquals(List.of(ROOT),request.support().roots());
        assertFalse(request.json().contains(RAW));
        assertEquals(reads.get(),bodyReads.size());
        assertFalse(bodyReads.isEmpty());
        assertFalse(bodyReads.contains(MESSAGE));
        assertTrue(proposals.getFirst().contains("[\"S1\",\"D1\"]"));
        assertEquals("The user reports preferring diagrams before code for tutorials.",
                scalar("SELECT text FROM memory_block WHERE source_id='"+trigger+"'"));
        assertEquals("2",scalar("SELECT support_count FROM memory_block WHERE source_id='"+trigger+"'"));
    }

    @Test void noSupportMeansNoInferredClaim() throws Exception {
        accept("For tutorials, please keep that same explanation order.");
        tick("tutorial-order",()->{},r->{});
        assertEquals("NOOP",scalar("SELECT processing_outcome FROM evidence WHERE id='"+trigger+"'"));
        assertEquals(0,blockReads.get());
        assertEquals("1",scalar("SELECT count(*) FROM memory_block"));
    }

    @Test void recallOnlyAndWrongRoots() throws Exception {
        accept(RAW);
        assertThrows(IllegalStateException.class,()->policy.support(UUID.randomUUID(),block,1,Set.of(ROOT,trigger),0,true));
        assertThrows(IllegalStateException.class,()->policy.support(UUID.randomUUID(),block,1,Set.of(trigger),0,true));
        tick("preference",()->{},r->{});
        assertNull(calls.getFirst().support());
        assertEquals(0,blockReads.get());
        assertEquals("1",scalar("SELECT support_count FROM memory_block WHERE source_id='"+trigger+"'"));
    }

    @Test void independentSwitches() throws Exception {
        accept(RAW);
        enable();
        policy.settings(UUID.randomUUID(),2,false,true).orElseThrow();
        tick("preference",()->{},r->{});
        assertEquals(0,reads.get()+blockReads.get()+calls.size());
        assertEquals(1,base.compose(clock,UUID.randomUUID(),"How should you explain code to me?").units().size());
        assertEquals("1",scalar("SELECT synthesis_cursor FROM settings"));
    }

    @Test void revokeBeforeHandoff() throws Exception {
        accept(RAW);
        enable();
        tick("preference",()->policy.support(UUID.randomUUID(),block,1,Set.of(ROOT),1,false).orElseThrow(),r->{});
        assertTrue(calls.isEmpty());
        assertEquals("RELEASED",scalar("SELECT state FROM memory_call WHERE job_id IN (SELECT id FROM memory_job WHERE source_seq=2)"));
    }

    @Test void revokeInFlight() throws Exception {
        accept(RAW);
        enable();
        tick("preference",()->{},r->policy.support(UUID.randomUUID(),block,1,Set.of(ROOT),1,false).orElseThrow());
        assertNotNull(calls.getFirst().support());
        assertEquals("1",scalar("SELECT synthesis_cursor FROM settings"));
        assertEquals("1",scalar("SELECT count(*) FROM memory_block"));
        assertEquals("KNOWN",scalar("SELECT state FROM memory_call WHERE job_id IN (SELECT id FROM memory_job WHERE source_seq=2)"));
        assertEquals("RETRY_WAIT",scalar("SELECT state FROM memory_job WHERE source_seq=2"));
    }

    @Test void rejectExcludedMember() throws Exception {
        accept(RAW);
        enable();
        sql("UPDATE evidence SET synthesis_excluded=true WHERE id='"+ROOT+"'");
        tick("preference",()->{},r->{});
        assertNull(calls.getFirst().support());
        assertEquals(0,blockReads.get());
    }

    @Test void allMembersRequiredBeforeSupportRead() throws Exception {
        accept(RAW);
        enable();
        tick("preference",()->{},r->{});
        UUID newer = trigger;
        UUID combined = UUID.fromString(scalar("SELECT id FROM memory_block WHERE source_id='"+newer+"'"));
        policy.support(UUID.randomUUID(),block,1,Set.of(ROOT),1,false).orElseThrow();
        var roots = Set.of(ROOT,newer);
        assertThrows(IllegalStateException.class,()->policy.support(UUID.randomUUID(),combined,1,roots,0,true));
        assertTrue(base.grants(clock).certify(OWNER,newer,"preference",Set.of(Purpose.DERIVED_RECALL)));
        policy.support(UUID.randomUUID(),combined,1,roots,0,true).orElseThrow();
        sql("UPDATE attempt SET status='CANCELLED',finished_at=now(); UPDATE evidence SET synthesis_excluded=true WHERE id='"+ROOT+"'");
        clock.advance(1);
        accept(RAW);
        calls.clear();
        blockReads.set(0);
        tick("preference",()->{},r->{});
        assertNull(calls.getFirst().support());
        assertEquals(0,blockReads.get());
        assertEquals("3",scalar("SELECT synthesis_cursor FROM settings"));
    }

    @Test void rejectProposalDroppingSupport() throws Exception {
        accept(RAW);
        enable();
        mock = (request,end,cancelled) -> new ModelGateway.Result(ModelGateway.Kind.COMPLETE,
                MemoryPlan.VALID,null,ModelGateway.Usage.unknown());
        tick("preference",()->{},r->{});
        assertNotNull(calls.getFirst().support());
        assertEquals("1",scalar("SELECT synthesis_cursor FROM settings"));
        assertEquals("CONSERVATIVE",scalar("SELECT state FROM memory_call WHERE job_id IN (SELECT id FROM memory_job WHERE source_seq=2)"));
    }

    @Test void directCorrectionIsDatedAndIndependent() throws Exception {
        policy.settings(UUID.randomUUID(),2,true,true).orElseThrow();
        enable();
        assertTrue(base.compose(clock,UUID.randomUUID(),SWITCH).units().isEmpty());
        assertEquals(1,base.compose(clock,UUID.randomUUID(),QUOTED).units().size());
        accept(SWITCH);
        tick("switch",()->{},r->{});
        assertNull(calls.getFirst().support());
        assertTrue(proposals.getFirst().contains(UPDATED),"The proposal must reflect the new direction");
        assertEquals(MemoryPlan.CLAIM,scalar("SELECT text FROM memory_block WHERE id='"+block+"'"));
        assertEquals("2",scalar("SELECT count(DISTINCT observed_at) FROM memory_block"));
        assertEquals(trigger.toString(),scalar("SELECT source_id FROM memory_support WHERE block_id<>'"+block+"'"));
        assertTrue(base.compose(clock,UUID.randomUUID(),QUERY).units().isEmpty(),"No stale or ungranted recall");
        assertTrue(base.grants(clock).certify(OWNER,trigger,"switch",Set.of(Purpose.DERIVED_RECALL)));
        var recalled = base.compose(clock,UUID.randomUUID(),QUERY).units();
        assertEquals(1,recalled.size());
        assertEquals(UPDATED,recalled.getFirst().text());
        sql("UPDATE attempt SET status='CANCELLED',finished_at=now()");
        accept("For tutorials, please keep that same explanation order.");
        tick("tutorial-order",()->{},r->{});
        assertNull(calls.getLast().support(),"Superseded support cannot feed another job");
        assertEquals("NOOP",scalar("SELECT processing_outcome FROM evidence WHERE id='"+trigger+"'"));
    }

    @Test void quoteDoesNotCorrect() throws Exception {
        policy.settings(UUID.randomUUID(),2,true,true).orElseThrow();
        accept(QUOTED);
        tick("quoted-switch",()->{},r->{});
        assertEquals("NOOP",scalar("SELECT processing_outcome FROM evidence WHERE id='"+trigger+"'"));
        assertEquals(1,base.compose(clock,UUID.randomUUID(),QUERY).units().size());
        assertEquals("1",scalar("SELECT count(*) FROM memory_block"));
    }

    @Test void protectManualObservation() throws Exception {
        sql("UPDATE memory_block SET pinned=true,manual=true");
        accept(SWITCH);
        tick("switch",()->{},r->{});
        assertEquals("MANUAL_CONFLICT",scalar("SELECT reason FROM memory_job WHERE source_seq=2"));
        assertEquals("true|true|false|1|"+MemoryPlan.CLAIM,scalar(
                "SELECT pinned||'|'||manual||'|'||archived||'|'||version||'|'||text FROM memory_block WHERE id='"+block+"'"));
        assertEquals(UPDATED,scalar("SELECT text FROM memory_block WHERE source_id='"+trigger+"'"));
    }

    @Test void expiredTriggerRecordsGap() throws Exception {
        accept(RAW);
        enable();
        clock.advance(30*86400);
        tick("preference",()->{},r->{});
        assertTrue(calls.isEmpty());
        assertEquals("GAP",scalar("SELECT processing_outcome FROM evidence WHERE id='"+trigger+"'"));
        assertEquals("2",scalar("SELECT synthesis_cursor FROM settings"));
    }

    @Test void retryAfterTransientUsesFreshAuthority() throws Exception {
        accept(RAW);
        enable();
        mock = new OfflineMemory("transient");
        tick("preference",()->{},r->{});
        assertEquals("1",scalar("SELECT synthesis_cursor FROM settings"));
        assertNotNull(calls.getFirst().support());
        policy.support(UUID.randomUUID(),block,1,Set.of(ROOT),1,false).orElseThrow();
        clock.advance(31);
        mock = new OfflineMemory("success");
        tick("preference",()->{},r->{});
        tick("preference",()->{},r->{});
        assertEquals(2,calls.size());
        assertNull(calls.getLast().support());
        assertEquals("2",scalar("SELECT synthesis_cursor FROM settings"));
        assertEquals("CONSERVATIVE,KNOWN",scalar("SELECT string_agg(state,',' ORDER BY ordinal) FROM memory_call WHERE job_id IN (SELECT id FROM memory_job WHERE source_seq=2)"));
    }
}
