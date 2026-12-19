package com.jellyai;

import com.jellyai.evidence.RecallGrants.Purpose;
import com.jellyai.memory.MemoryPlan;
import com.jellyai.memory.StructuralPlan;
import com.jellyai.memory.StructuralPlan.*;
import com.jellyai.memory.SyntheticMemoryFixtures;
import com.jellyai.account.OwnerFence;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import java.util.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL", matches=".+")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AtomicLineageTest {
    static final S104PostgresTest base = new S104PostgresTest();
    static final MutableClock clock = new MutableClock();
    static final UUID doc = UUID.randomUUID(), block = UUID.randomUUID();
    static final String query = "How should you explain code to me?";

    @BeforeAll static void upgrade() throws Exception {
        fixtureThrough("4");
        assertTrue(base.grants(clock).certify(OWNER,ROOT,"preference",Set.of(Purpose.DERIVED_RECALL)));
        sql("""
            UPDATE timeline SET next_seq=2;
            UPDATE settings SET recall_enabled=true,synthesis_cursor=1;
            UPDATE evidence SET processing_outcome='PROCESSED';
            INSERT INTO memory_job(id,owner,source_id,source_seq,epoch,source_revision,expected_cursor,
                observed_at,message_id,created_at,updated_at,state,outcome)
            SELECT gen_random_uuid(),owner,id,source_seq,2,eligibility_revision,0,
                observed_at,message_id,now(),now(),'COMPLETED','PROCESSED' FROM evidence;
            INSERT INTO memory_document(id,owner) SELECT '%s',owner FROM settings;
            INSERT INTO memory_block(id,owner,document_id,job_id,source_id,text,observed_at,created_at)
            SELECT '%s',owner,'%s',id,source_id,'%s',observed_at,now() FROM memory_job;
            INSERT INTO memory_block_source SELECT owner,id,source_id FROM memory_block
            """.formatted(doc,block,doc,MemoryPlan.CLAIM));
        Flyway.configure().dataSource(url,user,password).load().migrate();
    }

    @Test @Order(1) void upgradePreservesDirectRoot() throws Exception {
        assertEquals("t",scalar("SELECT to_regclass('memory_support') IS NOT NULL"),
                "Upgrade must preserve legacy lineage as an explicit direct set");
        assertEquals(ROOT.toString(),scalar("SELECT source_id FROM memory_support WHERE block_id='"+block+"'"));
        assertEquals(MemoryPlan.CLAIM,base.compose(clock,UUID.randomUUID(),query).units().getFirst().text());
        assertThrows(java.sql.SQLException.class, () -> sql("DELETE FROM memory_support WHERE block_id='"+block+"'"));
        assertEquals("1",scalar("SELECT count(*) FROM memory_support WHERE block_id='"+block+"'"));
    }

    static final UUID second = UUID.randomUUID(), copy = UUID.randomUUID();
    static final Revision initial = new Revision(1,1);
    static UUID other;

    static List<String> unsafeLabels() throws Exception {
        var cases = tools.jackson.databind.json.JsonMapper.builder().build()
                .readTree(new java.io.File("../docs/tasks/fixtures/s201-policy-v1.json")).get("cases");
        var labels = new ArrayList<String>();
        for (var row : cases) labels.add(row.get("body").asString());
        assertEquals(5,labels.size());
        labels.add("Unregistered metadata");
        return labels;
    }

    private String structuralState() throws Exception {
        var state = new StringBuilder();
        for (var table : List.of("memory_document","memory_block","memory_support","memory_block_source",
                "memory_plan_root","memory_job","settings")) {
            state.append(scalar("SELECT md5(COALESCE(string_agg(to_jsonb(t)::text,',' ORDER BY to_jsonb(t)::text),'')) FROM "+table+" t"));
        }
        return state.toString();
    }

    private void rejectMetadata(Change change) throws Exception {
        var read = inputs();
        String before = structuralState();
        assertThrows(IllegalArgumentException.class, () -> writer().apply(OWNER,read,List.of(change)));
        assertEquals(before,structuralState());
    }

    @ParameterizedTest(name="create case {index}") @MethodSource("unsafeLabels") @Order(7)
    void rejectCreateTitle(String unsafe) throws Exception {
        rejectMetadata(new Create(second,unsafe));
    }
    @ParameterizedTest(name="rename case {index}") @MethodSource("unsafeLabels") @Order(7)
    void rejectRenameTitle(String unsafe) throws Exception {
        rejectMetadata(new Rename(doc,unsafe,List.of("Guides")));
    }
    @ParameterizedTest(name="alias case {index}") @MethodSource("unsafeLabels") @Order(7)
    void rejectRenameAlias(String unsafe) throws Exception {
        rejectMetadata(new Rename(doc,"Examples",List.of("Guides",unsafe)));
    }

    @Test @Order(8) void mixedMetadataRollback() throws Exception {
        var read = inputs();
        var plan = List.<Change>of(new Create(second,"Learning"),
                new Upsert(copy,second,MemoryPlan.CLAIM,Set.of(ROOT,other)),
                new Rename(doc,"Examples",List.of("Guides",unsafeLabels().get(2))));
        var before = structuralState();
        assertThrows(IllegalArgumentException.class, () -> writer().apply(OWNER,read,plan));
        assertEquals(before,structuralState());
        assertTrue(writer().apply(OWNER,read,List.of(plan.get(0),plan.get(1),
                new Rename(doc,"Examples",List.of("Guides")))));
        assertEquals("Examples|Guides",scalar("SELECT title||'|'||(aliases->>0) FROM memory_document WHERE id='"+doc+"'"));
        assertEquals("Learning",scalar("SELECT title FROM memory_document WHERE id='"+second+"'"));
    }

    @Test @Order(99) void mixedOwnersBeforeBodyRead() throws Exception {
        var j = JdbcClient.create(base.ds());
        var accounts = new com.jellyai.account.Accounts(j);
        var timelines = new com.jellyai.conversation.Timelines(j);
        var owners = new ArrayList<UUID>();
        var roots = new ArrayList<UUID>();
        for (String name : List.of("owner-a","owner-b")) {
            UUID person = accounts.createOwner(name,name,UUID.randomUUID().toString());
            timelines.createFor(person);
            owners.add(person);
            j.sql("UPDATE settings SET auto_enabled=(owner=?)").param(person).update();
            var turn = base.store(clock).accept(person,UUID.randomUUID(),"I prefer diagrams before code.").receipt();
            roots.add(j.sql("SELECT id FROM evidence WHERE owner=? AND message_id=? AND state='ACTIVE'")
                    .params(person,turn.userMessageId()).query(UUID.class).single());
        }
        var owner = owners.getFirst();
        var local = roots.getFirst();
        var foreign = roots.getLast();
        assertNotEquals(local,foreign);
        j.sql("UPDATE settings SET auto_enabled=true WHERE owner=?").param(owner).update();
        var bindings = new SyntheticMemoryFixtures(owner+":"+local+":preference,"+
                owners.getLast()+":"+foreign+":preference");
        var fence = new OwnerFence();
        var primary = base.ds();
        var jdbc = JdbcClient.create(primary);
        j.sql("UPDATE settings SET auto_enabled=false WHERE owner=?").param(owners.getLast()).update();
        new com.jellyai.memory.MemoryEngine(jdbc,new DataSourceTransactionManager(primary),
                new com.jellyai.account.OwnerPolicies(jdbc),fence,bindings,
                new com.jellyai.gateway.OfflineMemory("success"),clock).tick();
        j.sql("UPDATE settings SET auto_enabled=true WHERE owner=?").param(owners.getLast()).update();
        assertEquals(1L,j.sql("SELECT count(*) FROM memory_block WHERE owner=?").param(owner).query(Long.class).single());
        var reads = new java.util.concurrent.atomic.AtomicInteger();
        var observed = base.observeSql((statement,after) -> {
            if (!after && statement.startsWith("SELECT content FROM message")) reads.incrementAndGet();
        });
        var service = new StructuralPlan(JdbcClient.create(observed),new DataSourceTransactionManager(observed),
                fence,bindings,clock);
        String before = structuralState();
        var mixed = new ReadSet(1,Map.of(),Map.of(),Map.of(local,initial,foreign,initial));
        var create = new Create(second,"Learning");
        assertThrows(IllegalArgumentException.class, () -> service.apply(owner,mixed,List.of(create,
                new Upsert(copy,second,MemoryPlan.CLAIM,Set.of(local,foreign)))));
        assertEquals(0,reads.get());
        assertEquals(before,structuralState());
        var permitted = new ReadSet(1,Map.of(),Map.of(),Map.of(local,initial));
        assertTrue(service.apply(owner,permitted,List.of(create,
                new Upsert(copy,second,MemoryPlan.CLAIM,Set.of(local)))));
        assertEquals(1,reads.get());
        assertEquals(local,j.sql("SELECT source_id FROM memory_plan_root WHERE owner=? AND block_id=?")
                .params(owner,copy).query(UUID.class).single());
    }

    StructuralPlan writer() {
        var ds = base.ds();
        return new StructuralPlan(JdbcClient.create(ds), new DataSourceTransactionManager(ds),
                new OwnerFence(), new SyntheticMemoryFixtures(OWNER+":"+ROOT+":preference,"+
                OWNER+":"+other+":preference"), clock);
    }

    @BeforeEach void resetPlan() throws Exception {
        sql("""
            DELETE FROM attempt_memory_root;
            DELETE FROM memory_block_source WHERE block_id<>'%s';
            DELETE FROM memory_block WHERE id<>'%s';
            DELETE FROM memory_document WHERE id<>'%s';
            UPDATE memory_document SET version=1,archived=false;
            UPDATE memory_block SET version=1,archived=false;
            UPDATE settings SET epoch=2;
            UPDATE evidence SET metadata_visible=true;
            UPDATE memory_block SET pinned=false,manual=false
            """.formatted(block,block,doc));
    }

    ReadSet inputs() throws Exception {
        other = base.append("I prefer diagrams before code.",clock.instant());
        sql("UPDATE evidence SET auto_allowed_at_ingest=true; UPDATE settings SET auto_enabled=true");
        return new ReadSet(2,Map.of(doc,1L),Map.of(block,1L),Map.of(ROOT,initial,other,initial));
    }

    @Test @Order(2) void rollbackAllRoots() throws Exception {
        var read = inputs();
        var plan = List.<Change>of(new Create(second,"Learning"),
                new Upsert(copy,second,MemoryPlan.CLAIM,Set.of(ROOT,other)));
        sql("""
            CREATE FUNCTION fail_after_document() RETURNS trigger LANGUAGE plpgsql AS $$
            BEGIN RAISE EXCEPTION 'injected after document'; END $$;
            CREATE TRIGGER fault BEFORE INSERT ON memory_block FOR EACH ROW EXECUTE FUNCTION fail_after_document()
            """);
        try {
            var failure = assertThrows(org.springframework.dao.DataAccessException.class,
                    () -> writer().apply(OWNER,read,plan));
            assertTrue(failure.getMostSpecificCause().getMessage().contains("injected after document"));
        } finally {
            sql("DROP TRIGGER fault ON memory_block");
        }
        assertEquals("1",scalar("SELECT count(*) FROM memory_document"));
        assertEquals("1",scalar("SELECT count(*) FROM memory_support"));
        assertThrows(IllegalArgumentException.class, () -> writer().apply(OWNER,read,List.of(
                new Create(second,"Learning"),new Upsert(copy,second,MemoryPlan.CLAIM,Set.of(ROOT,UUID.randomUUID())))));
        assertThrows(IllegalArgumentException.class, () -> writer().apply(OWNER,read,List.of(
                new Create(second,"Learning"),new Upsert(copy,second,MemoryPlan.CLAIM,Set.of()))));
        assertTrue(writer().apply(OWNER,read,plan));
        assertEquals("2",scalar("SELECT count(DISTINCT document_id) FROM memory_block b JOIN memory_support s ON b.id=s.block_id WHERE s.source_id='"+ROOT+"'"));
        assertEquals("2",scalar("SELECT count(*) FROM memory_support WHERE block_id='"+copy+"'"));
        assertThrows(IllegalArgumentException.class, () -> writer().apply(OWNER,read,plan));
        assertEquals("2",scalar("SELECT count(*) FROM memory_block"));
    }

    @Test @Order(3) void preserveSupportOnMove() throws Exception {
        var original = inputs();
        assertTrue(writer().apply(OWNER,original,List.of(new Create(second,"Learning"),
                new Upsert(copy,second,MemoryPlan.CLAIM,Set.of(ROOT,other)))));
        var read = new ReadSet(2,Map.of(doc,1L,second,1L),Map.of(copy,1L),Map.of(ROOT,initial,other,initial));
        assertThrows(IllegalArgumentException.class, () -> writer().apply(OWNER,read,List.of(new ArchiveDocument(second))));
        assertTrue(writer().apply(OWNER,read,List.of(new Rename(doc,"Examples",List.of("Guides")),
                new Move(copy,doc,2),new ArchiveDocument(second))));
        assertEquals(doc.toString(),scalar("SELECT document_id FROM memory_block WHERE id='"+copy+"'"));
        assertEquals("2",scalar("SELECT count(*) FROM memory_support WHERE block_id='"+copy+"'"));
        assertEquals("2",scalar("SELECT version FROM memory_block WHERE id='"+copy+"'"));
        assertThrows(IllegalArgumentException.class, () -> writer().apply(OWNER,read,List.of(new ArchiveBlock(copy))));
    }

    @Test @Order(4) void jobProjectionChecksEveryRoot() throws Exception {
        var original = inputs();
        assertTrue(writer().apply(OWNER,original,List.of(new Create(second,"Learning"),
                new Upsert(copy,second,MemoryPlan.CLAIM,Set.of(ROOT,other)),new ArchiveBlock(block))));
        var jobs = new com.jellyai.memory.MemoryJobs(JdbcClient.create(base.ds()));
        UUID job = UUID.fromString(scalar("SELECT id FROM memory_job"));
        assertEquals(List.of(copy),jobs.get(OWNER,job).blockIds(),"Archived IDs must disappear");
        sql("UPDATE evidence SET metadata_visible=false WHERE id='"+other+"'");
        assertTrue(jobs.get(OWNER,job).blockIds().isEmpty(),"Hidden secondary root must hide the assertion");
    }

    @Test @Order(5) void unauthorizedAndStaleDependencies() throws Exception {
        var original = inputs();
        var changes = List.<Change>of(new Create(second,"Learning"),new Move(block,second,1));
        for (String flag : List.of("manual","pinned")) {
            sql("UPDATE memory_block SET "+flag+"=true");
            assertThrows(IllegalArgumentException.class, () -> writer().apply(OWNER,original,changes));
            assertEquals("1",scalar("SELECT count(*) FROM memory_document"));
            sql("UPDATE memory_block SET "+flag+"=false");
        }
        assertThrows(IllegalArgumentException.class, () -> writer().apply(UUID.randomUUID(),original,changes));
        sql("UPDATE message SET content='different' WHERE id=(SELECT message_id FROM evidence WHERE id='"+other+"')");
        assertThrows(IllegalArgumentException.class, () -> writer().apply(OWNER,original,changes));
        assertEquals(doc.toString(),scalar("SELECT document_id FROM memory_block"));
    }

    @Test @Order(6) void allRootsBeforeReadAndAtHandoff() throws Exception {
        var original = inputs();
        assertTrue(writer().apply(OWNER,original,List.of(new Create(second,"Learning"),
                new Upsert(copy,second,MemoryPlan.CLAIM,Set.of(ROOT,other)),new ArchiveBlock(block))));
        var reads = new java.util.concurrent.atomic.AtomicInteger();
        var ds = base.observeSql((statement,after) -> {
            if (!after && statement.startsWith("SELECT text FROM memory_block")) reads.incrementAndGet();
        });
        var jdbc = JdbcClient.create(ds);
        var ctx = new com.jellyai.context.RecallContext(jdbc,new com.jellyai.account.OwnerPolicies(jdbc),clock);
        var tx = new org.springframework.transaction.support.TransactionTemplate(new DataSourceTransactionManager(ds));
        var denied = assertDoesNotThrow(() -> tx.execute(s ->
                ctx.assemble(OWNER,UUID.randomUUID(),query,"UTC","vi-VN")),
                "A shared origin must allow individual block decisions");
        assertTrue(denied.units().isEmpty(),"One authorized root cannot expose a two-root assertion");
        assertEquals(0,reads.get());
        assertTrue(base.grants(clock).certify(OWNER,other,"preference",Set.of(Purpose.DERIVED_RECALL)));
        var receipt = base.store(clock).accept(OWNER,UUID.randomUUID(),query).receipt();
        var life = base.lifecycle(clock,ds,new OwnerFence());
        var dispatch = life.prepareWorker(life.claim(receipt.attemptId()).orElseThrow()).orElseThrow();
        assertTrue(dispatch.envelope().serialized().contains(MemoryPlan.CLAIM));
        assertTrue(reads.get()>0);
        assertEquals("2",scalar("SELECT count(*) FROM attempt_memory_root WHERE block_id='"+copy+"'"));
        assertEquals("3",scalar("SELECT lineage_count FROM attempt_context_binding"));
        assertEquals("2",scalar("SELECT min(jsonb_array_length(admitted_metadata->'roots')) FROM attempt_memory_root"));
        assertTrue(base.grants(clock).revoke(OWNER,other,Purpose.DERIVED_RECALL));
        var task = new java.util.concurrent.FutureTask<Void>(() -> fail("unauthorized handoff"));
        assertFalse(life.initiate(dispatch,task));
        assertTrue(base.compose(clock,UUID.randomUUID(),query).units().isEmpty());
    }
}
