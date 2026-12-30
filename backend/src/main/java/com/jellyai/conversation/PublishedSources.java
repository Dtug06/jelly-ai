package com.jellyai.conversation;

import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import static com.jellyai.conversation.SyntheticTools.Source;

/** Fixed fixture assertions. Unknown assertions never inherit authority from a valid marker. */
final class PublishedSources {
    record Answer(String text,Source source){}
    static Answer resolve(String intent,String raw,Map<String,Source> registry){
        if(raw.equals("ok"))return new Answer(raw,null);
        if(raw.equals("The exhibit opens at 09:00. [S1]")&&registry.containsKey("S1")
                &&Set.of("Synthetic bulletin","Synthetic search Da Nang [PRIVATE]").contains(intent))
            return new Answer("The exhibit opens at 09:00.",registry.get("S1"));
        if(raw.equals("24 °C [WX1]")&&registry.containsKey("WX1"))return new Answer("24 °C",registry.get("WX1"));
        // Non-assertive synthetic completion and byte-boundary fixtures only.
        if(registry.isEmpty()&&(raw.equals("final")||raw.matches("x+|é+")))return new Answer(raw,null);
        return null;
    }

    static void save(JdbcClient db,UUID owner,UUID attempt,Source source){
        if(source==null)return;
        if(db.sql("""
            INSERT INTO published_source(owner,attempt_id,source_id,title,url,fetched_at,published_at,valid_until,unit)
            SELECT ?,?,?,?,?,?,?,?,? FROM attempt_context_binding
            WHERE owner=? AND attempt_id=? AND lineage_count=1
            """).params(owner,attempt,source.sourceId(),source.title(),source.url(),source.fetchedAt(),
                source.publishedAt(),source.validUntil(),source.unit(),owner,attempt).update()!=1)
            throw new IllegalStateException("Unsupported publication lineage");
    }

    static List<Object> read(JdbcClient db,UUID owner,UUID attempt){
        // Catalog prompts have only CURRENT_INPUT. Deny any broader or incomplete binding.
        return db.sql("""
            SELECT p.*,o.metadata_digest FROM published_source p JOIN attempt a ON a.owner=p.owner AND a.id=p.attempt_id
            JOIN account u ON u.id=p.owner AND u.status='ACTIVE'
            JOIN attempt_context_binding b ON b.owner=p.owner AND b.attempt_id=p.attempt_id
            JOIN offline_source o ON o.reservation_id=b.reservation_id AND o.source_id=p.source_id
            JOIN offline_tool_result t ON t.reservation_id=o.reservation_id AND t.position=o.position
              AND ((o.source_id='S1' AND t.tool_name IN ('web_search','web_fetch'))
                 OR (o.source_id='WX1' AND t.tool_name='get_weather'))
            JOIN settings s ON s.owner=p.owner AND s.epoch=b.policy_epoch
            JOIN attempt_evidence r ON r.owner=p.owner AND r.attempt_id=p.attempt_id AND r.use_purpose='CURRENT_INPUT'
            JOIN evidence e ON e.owner=r.owner AND e.id=r.evidence_id AND e.state='ACTIVE' AND e.metadata_visible
            JOIN message m ON m.owner=e.owner AND m.id=e.message_id AND m.turn_id=a.turn_id AND m.role='USER'
            WHERE p.owner=? AND p.attempt_id=? AND a.status='COMPLETED' AND NOT a.privacy_invalid
            AND b.lineage_count=1 AND r.admitted_metadata->>'source'=e.id::text
            AND r.admitted_metadata->>'message'=m.id::text
            AND r.admitted_metadata->>'rootRevision'=e.eligibility_revision::text
            AND r.admitted_metadata->>'messageRevision'=m.content_revision::text
            AND NOT EXISTS(SELECT 1 FROM privacy_receipt WHERE owner=p.owner AND status='MANIFEST_PENDING')
            """)
            .params(owner,attempt).query((r,n)->{
                var source=new Source(r.getString("source_id"),r.getString("title"),
                    r.getString("url"),r.getString("fetched_at"),r.getString("published_at"),r.getString("valid_until"),r.getString("unit"));
                var digest=com.jellyai.context.RecallCatalog.digest(JSON.writeValueAsString(source));
                return digest.equals(r.getString("metadata_digest"))?(Object)source:null;
            }).list().stream().filter(Objects::nonNull).toList();
    }
    private static final tools.jackson.databind.json.JsonMapper JSON=new tools.jackson.databind.json.JsonMapper();
}
