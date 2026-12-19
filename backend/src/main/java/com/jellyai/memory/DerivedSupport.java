package com.jellyai.memory;

import com.jellyai.context.RecallCatalog;
import com.jellyai.gateway.MemoryGateway.Support;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Metadata only. Caller owns the settings lock and transaction. */
public final class DerivedSupport {
    private DerivedSupport() {}

    /** One matching assertion at most. A recall grant never enters this selection. */
    static Support select(JdbcClient jdbc, UUID owner, UUID trigger, String fixture, Instant now) {
        String relevant = "tutorial-order".equals(fixture) ? "preference" : fixture;
        if (!Set.of("S201-A","preference").contains(relevant)) return null;
        record Grant(UUID block, long version, long revision, String binding, Set<UUID> roots) {}
        var grants = jdbc.sql("""
            SELECT g.block_id,g.block_version,g.revision,g.binding,g.roots
            FROM synthesis_support g JOIN settings s ON s.owner=g.owner
            JOIN memory_block b ON b.owner=g.owner AND b.id=g.block_id
            WHERE g.owner=? AND s.auto_enabled AND g.enabled AND g.policy_epoch<=s.epoch
              AND g.block_version=b.version AND NOT (?=ANY(g.roots))
            ORDER BY b.observed_at DESC,b.id
            """).params(owner,trigger).query((r,n)->new Grant(r.getObject(1,UUID.class),
                r.getLong(2),r.getLong(3),r.getString(4),Set.of((UUID[])r.getArray(5).getArray()))).list();
        for (var grant : grants) {
            var b = resolve(jdbc,owner,grant.block,now).orElse(null);
            if (b==null || !b.fixture.equals(relevant) || b.version!=grant.version
                    || !b.digest.equals(grant.binding) || !grant.roots.equals(Set.copyOf(b.roots))) continue;
            var expected = RecallCatalog.fixture(relevant).orElseThrow().derived();
            var text = jdbc.sql("SELECT text FROM memory_block WHERE owner=? AND id=? AND version=?")
                    .params(owner,b.block,b.version).query(String.class).single();
            if (!expected.equals(text)) continue;
            return new Support("DERIVED_SUPPORT",b.block,b.version,b.roots,grant.revision,
                    RecallCatalog.digest(b.digest+"/"+grant.revision+"/"+text),text);
        }
        return null;
    }

    public record Binding(UUID block, long version, List<UUID> roots, String digest, String fixture) {
        public Binding { roots = List.copyOf(roots); }
    }

    public static Optional<Binding> resolve(JdbcClient jdbc, UUID owner, UUID block, Instant now) {
        record Link(UUID id, int count, long version, UUID origin, String fixture, String identity) {}
        var links = jdbc.sql("""
            SELECT b.version,b.support_count,b.source_id AS origin,e.id,a.fixture_id,a.catalog_version,
                   a.content_digest,e.observed_at,
                   jsonb_build_array(e.id,e.message_id,e.source_seq,e.eligibility_revision,m.content_revision,
                      a.fixture_id,a.catalog_version,a.content_digest,a.verification_epoch,
                      c.revision,u.revision,d.id,d.version)::text AS identity
            FROM memory_block b JOIN memory_document d ON d.owner=b.owner AND d.id=b.document_id
            JOIN memory_block_source l ON l.owner=b.owner AND l.block_id=b.id AND l.source_id=b.source_id
            JOIN memory_support s ON s.owner=b.owner AND s.block_id=b.id
            JOIN evidence e ON e.owner=s.owner AND e.id=s.source_id AND e.message_id=s.message_id
            JOIN message m ON m.owner=e.owner AND m.id=e.message_id AND m.role='USER'
            JOIN recall_attestation a ON a.owner=e.owner AND a.source_id=e.id AND a.message_id=m.id
            JOIN settings cfg ON cfg.owner=e.owner
            LEFT JOIN durable_memory_consent c ON c.owner=e.owner AND c.source_id=e.id
            LEFT JOIN policy_use u ON u.owner=e.owner AND u.source_id=e.id AND u.purpose='AUTO_SYNTHESIS'
            WHERE b.owner=? AND b.id=? AND b.state='ACTIVE' AND NOT b.archived AND NOT d.archived
              AND e.state='ACTIVE' AND NOT e.synthesis_excluded AND e.auto_allowed_at_ingest
              AND NOT EXISTS (SELECT 1 FROM memory_order_change x WHERE x.owner=e.owner AND x.earlier_source=e.id)
              AND e.eligibility_revision=s.eligibility_revision AND m.content_revision=s.message_revision
              AND a.observed_at=e.observed_at AND a.source_seq=e.source_seq AND a.message_revision=m.content_revision
              AND a.verification_epoch<=cfg.epoch
              AND (a.fixture_id='preference' OR (a.fixture_id='S201-A'
                   AND a.eligibility_at_verification=e.eligibility_revision AND c.decision='GRANTED'
                   AND u.enabled AND u.consent_revision=c.revision
                   AND u.policy_epoch BETWEEN a.verification_epoch AND cfg.epoch))
            ORDER BY e.id FOR UPDATE OF b,d,s,e,m,a
            """).params(owner,block).query((r,n) -> {
                String id = r.getString("fixture_id");
                String catalog = RecallCatalog.sensitive(id) ? RecallCatalog.POLICY_VERSION : RecallCatalog.VERSION;
                var fixture = RecallCatalog.fixture(id).orElseThrow();
                if (!catalog.equals(r.getString("catalog_version"))
                        || !RecallCatalog.digest(fixture.input()).equals(r.getString("content_digest"))
                        || r.getTimestamp("observed_at").toInstant().isAfter(now)) return null;
                return new Link(r.getObject("id",UUID.class),r.getInt("support_count"),r.getLong("version"),
                        r.getObject("origin",UUID.class),id,r.getString("identity"));
            }).list();
        if (links.isEmpty() || links.size()>7 || links.stream().anyMatch(Objects::isNull)) return Optional.empty();
        var first = links.getFirst();
        var roots = links.stream().map(Link::id).toList();
        if (links.size()!=first.count || !roots.contains(first.origin)
                || links.stream().anyMatch(l -> !l.fixture.equals(first.fixture))) return Optional.empty();
        var digest = RecallCatalog.digest("support-v1/"+owner+"/"+block+"/"+first.version+"/"+
                links.stream().map(Link::identity).toList());
        return Optional.of(new Binding(block,first.version,roots,digest,first.fixture));
    }
}
