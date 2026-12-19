package com.jellyai.memory;

import com.jellyai.account.OwnerFence;
import com.jellyai.account.OwnerPolicies;
import com.jellyai.evidence.SynthesisSources;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Internal typed plan. IDs and read dependencies are resolved by the application. */
public final class StructuralPlan {
    public sealed interface Change permits Create, Rename, Upsert, Move, ArchiveBlock, ArchiveDocument {}
    public record Create(UUID id, String title) implements Change {}
    public record Rename(UUID id, String title, List<String> aliases) implements Change {
        public Rename { aliases = List.copyOf(aliases); }
    }
    public record Upsert(UUID id, UUID document, String text, Set<UUID> roots) implements Change {
        public Upsert { roots = Set.copyOf(roots); }
    }
    public record Move(UUID id, UUID document, int position) implements Change {}
    public record ArchiveBlock(UUID id) implements Change {}
    public record ArchiveDocument(UUID id) implements Change {}
    public record Revision(long eligibility, long message) {}
    public record ReadSet(long epoch, Map<UUID,Long> documents, Map<UUID,Long> blocks,
                          Map<UUID,Revision> sources) {
        public ReadSet {
            documents = Map.copyOf(documents);
            blocks = Map.copyOf(blocks);
            sources = Map.copyOf(sources);
        }
    }
    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final OwnerFence fence;
    private final SyntheticMemoryFixtures fixtures;
    private final Clock clock;

    public StructuralPlan(JdbcClient jdbc, PlatformTransactionManager manager, OwnerFence fence,
                          SyntheticMemoryFixtures fixtures, Clock clock) {
        this.jdbc = jdbc;
        tx = new TransactionTemplate(manager);
        this.fence = fence;
        this.fixtures = fixtures;
        this.clock = clock;
    }

    public boolean apply(UUID owner, ReadSet read, List<Change> changes) {
        var plan = List.copyOf(changes);
        check(plan.size()<=16 && read.documents.size()<=16 && read.blocks.size()<=32 && read.sources.size()<=32);
        if (plan.isEmpty()) return false;
        return Boolean.TRUE.equals(fence.withOwner(owner, () -> tx.execute(status -> {
            var policies = new OwnerPolicies(jdbc);
            var policy = policies.lock(owner).orElseThrow(StructuralPlan::invalid);
            check(policy.epoch()==read.epoch && policy.autoEnabled());
            new Apply(owner,read,new SynthesisSources(jdbc,policies)).execute(plan);
            return true;
        })));
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid or stale memory plan");
    }
    private static void check(boolean ok) { if (!ok) throw invalid(); }

    static void recordSupport(JdbcClient jdbc, UUID owner, UUID plan, long epoch, UUID id) {
        check(jdbc.sql("""
            INSERT INTO memory_plan_root
            SELECT b.owner,?,b.id,b.version,r.source_id,r.eligibility_revision,r.message_revision,?
            FROM memory_block b JOIN memory_support r ON r.owner=b.owner AND r.block_id=b.id
            WHERE b.owner=? AND b.id=?
            """).params(plan,epoch,owner,id).update()>0);
    }

    // Labels have no evidence lineage. Only persist the finite synthetic vocabulary.
    private static final Set<String> LABELS = Set.of("Memory","Learning","Examples","Guides");

    private static String label(String input) {
        check(input != null);
        var value = java.text.Normalizer.normalize(input.strip(),java.text.Normalizer.Form.NFC);
        check(LABELS.contains(value));
        return value;
    }

    private record Block(UUID document, UUID origin, int count, boolean protectedBlock) {}
    private record Input(SynthesisSources.Meta meta, SyntheticMemoryFixtures.Fixture fixture) {}

    /** All state below is confined to a single fenced transaction. */
    private final class Apply {
        final UUID owner, planId = UUID.randomUUID();
        final ReadSet read;
        final SynthesisSources sources;
        final Map<UUID,Input> inputs = new TreeMap<>();
        final Map<UUID,Block> blocks = new TreeMap<>();
        final Set<UUID> created = new HashSet<>(), retired = new HashSet<>(), dirty = new TreeSet<>();
        final Set<UUID> written = new TreeSet<>();

        Apply(UUID owner, ReadSet read, SynthesisSources sources) {
            this.owner=owner;
            this.read=read;
            this.sources=sources;
        }

        void execute(List<Change> plan) {
            for (UUID root : new TreeSet<>(read.sources.keySet())) lockSource(root);
            for (UUID id : new TreeSet<>(read.documents.keySet())) {
                var version = jdbc.sql("""
                    SELECT version FROM memory_document WHERE owner=? AND id=? AND NOT archived FOR UPDATE
                    """).params(owner,id).query(Long.class).optional().orElseThrow(StructuralPlan::invalid);
                check(version.equals(read.documents.get(id)));
            }
            for (UUID id : new TreeSet<>(read.blocks.keySet())) lockBlock(id);
            for (Change op : plan) {
                switch (op) {
                    case Create c -> {
                        check(!read.documents.containsKey(c.id) && created.add(c.id));
                        check(jdbc.sql("""
                            INSERT INTO memory_document(id,owner,document_key,title)
                            VALUES (?,?,NULL,?) ON CONFLICT DO NOTHING
                            """).params(c.id,owner,label(c.title)).update()==1);
                    }
                    case Rename r -> {
                        touch(r.id);
                        var aliases = r.aliases.stream().map(StructuralPlan::label).distinct().toList();
                        check(aliases.size()<=8 && aliases.size()==r.aliases.size());
                        jdbc.sql("UPDATE memory_document SET title=?,aliases=CAST(? AS jsonb) WHERE owner=? AND id=?")
                                .params(label(r.title),tools.jackson.databind.json.JsonMapper.builder().build()
                                        .writeValueAsString(aliases),owner,r.id).update();
                    }
                    case Move m -> {
                        edit(m.id);
                        touch(m.document);
                        check(m.position>=0);
                        jdbc.sql("UPDATE memory_block SET document_id=?,position=?,version=version+1 WHERE owner=? AND id=?")
                                .params(m.document,m.position,owner,m.id).update();
                    }
                    case ArchiveBlock a -> {
                        edit(a.id);
                        jdbc.sql("UPDATE memory_block SET archived=true,version=version+1 WHERE owner=? AND id=?")
                                .params(owner,a.id).update();
                    }
                    case ArchiveDocument a -> {
                        touch(a.id);
                        check(jdbc.sql("""
                            UPDATE memory_document SET archived=true,document_key=NULL WHERE owner=? AND id=?
                            AND NOT EXISTS (SELECT 1 FROM memory_block WHERE owner=? AND document_id=?
                              AND NOT archived AND state='ACTIVE')
                            """).params(owner,a.id,owner,a.id).update()==1);
                        retired.add(a.id);
                    }
                    case Upsert u -> upsert(u);
                }
            }
            for (UUID id : dirty) if (!created.contains(id)) {
                check(jdbc.sql("UPDATE memory_document SET version=version+1 WHERE owner=? AND id=? AND version=?")
                        .params(owner,id,read.documents.get(id)).update()==1);
            }
            for (UUID id : written) recordSupport(jdbc,owner,planId,read.epoch,id);
            var now = clock.instant();
            for (var input : inputs.values()) check(SynthesisSources.eligibility(input.meta,now)==null);
        }

        void lockSource(UUID root) {
            var revision = read.sources.get(root);
            long seq = jdbc.sql("""
                SELECT e.source_seq FROM evidence e JOIN message m ON m.owner=e.owner AND m.id=e.message_id
                WHERE e.owner=? AND e.id=? AND e.eligibility_revision=? AND m.content_revision=?
                    AND m.role='USER' FOR UPDATE OF e,m
                """).params(owner,root,revision.eligibility,revision.message).query(Long.class)
                    .optional().orElseThrow(StructuralPlan::invalid);
            var meta = sources.lock(owner,seq).orElseThrow(StructuralPlan::invalid);
            check(SynthesisSources.eligibility(meta,clock.instant())==null);
            var fixture = fixtures.find(owner,root).orElseThrow(StructuralPlan::invalid);
            check(fixture.permitsClaim() && !fixture.excluded());
            inputs.put(root,new Input(meta,fixture));
        }

        void lockBlock(UUID id) {
            var block = jdbc.sql("""
                SELECT document_id,source_id,support_count,pinned OR manual FROM memory_block b
                WHERE owner=? AND id=? AND version=? AND state='ACTIVE' AND NOT archived AND EXISTS (
                    SELECT 1 FROM memory_block_source l WHERE l.owner=b.owner AND l.block_id=b.id AND l.source_id=b.source_id)
                FOR UPDATE
                """).params(owner,id,read.blocks.get(id)).query((r,n) -> new Block(r.getObject(1,UUID.class),
                    r.getObject(2,UUID.class),r.getInt(3),r.getBoolean(4))).optional().orElseThrow(StructuralPlan::invalid);
            check(read.documents.containsKey(block.document));
            var links = jdbc.sql("""
                SELECT source_id,eligibility_revision,message_revision FROM memory_support
                WHERE owner=? AND block_id=? ORDER BY source_id FOR UPDATE
                """).params(owner,id).query((r,n) -> {
                    UUID root = r.getObject(1,UUID.class);
                    check(new Revision(r.getLong(2),r.getLong(3)).equals(read.sources.get(root)));
                    return root;
                }).list();
            check(links.size()==block.count && links.contains(block.origin));
            blocks.put(id,block);
        }

        void touch(UUID id) {
            check((read.documents.containsKey(id) || created.contains(id)) && !retired.contains(id));
            dirty.add(id);
        }

        void edit(UUID id) {
            var block = blocks.get(id);
            check(block!=null && !block.protectedBlock && written.add(id));
            touch(block.document);
        }

        void upsert(Upsert u) {
            touch(u.document);
            check(!u.roots.isEmpty() && u.roots.size()<=8 && inputs.keySet().containsAll(u.roots));
            for (UUID root : u.roots) {
                var input = inputs.get(root);
                var body = sources.consume(input.meta,clock.instant()).orElseThrow(StructuralPlan::invalid);
                check(input.fixture.input().equals(body) && MemoryPlan.expectedClaim(body).equals(u.text));
            }
            UUID origin;
            if (blocks.containsKey(u.id)) {
                edit(u.id);
                origin=blocks.get(u.id).origin;
                check(u.roots.containsAll(jdbc.sql("SELECT source_id FROM memory_support WHERE owner=? AND block_id=?")
                        .params(owner,u.id).query(UUID.class).list()));
                jdbc.sql("""
                    UPDATE memory_block SET document_id=?,text=?,version=version+1,support_count=?
                    WHERE owner=? AND id=?
                    """).params(u.document,u.text,u.roots.size(),owner,u.id).update();
            } else {
                check(written.add(u.id));
                var job = jdbc.sql("""
                    SELECT id,source_id FROM memory_job WHERE owner=:owner AND state='COMPLETED' AND outcome='PROCESSED'
                    AND source_id IN (:roots) ORDER BY source_seq LIMIT 1
                    """).param("owner",owner).param("roots",u.roots)
                        .query((r,n) -> Map.entry(r.getObject(1,UUID.class),r.getObject(2,UUID.class)))
                        .optional().orElseThrow(StructuralPlan::invalid);
                origin=job.getValue();
                check(jdbc.sql("""
                    INSERT INTO memory_block(id,owner,document_id,job_id,source_id,text,observed_at,created_at,support_count,creation_plan)
                    VALUES (?,?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING
                    """).params(u.id,owner,u.document,job.getKey(),origin,u.text,
                            Timestamp.from(inputs.get(origin).meta.observed()),Timestamp.from(clock.instant()),u.roots.size(),planId).update()==1);
                jdbc.sql("INSERT INTO memory_block_source(owner,block_id,source_id) VALUES (?,?,?)")
                        .params(owner,u.id,origin).update();
            }
            for (UUID root : u.roots) if (!root.equals(origin)) {
                var input = inputs.get(root);
                jdbc.sql("""
                    INSERT INTO memory_support VALUES (?,?,?,?,?,?) ON CONFLICT DO NOTHING
                    """).params(owner,u.id,root,input.meta.message(),input.meta.revision(),read.sources.get(root).message).update();
            }
        }
    }
}
