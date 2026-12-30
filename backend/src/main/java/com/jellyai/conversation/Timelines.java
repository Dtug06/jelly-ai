package com.jellyai.conversation;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class Timelines {
    private final JdbcClient jdbc;

    private com.jellyai.account.OwnerFence gate=new com.jellyai.account.OwnerFence();
    @org.springframework.beans.factory.annotation.Autowired
    public Timelines(JdbcClient jdbc,com.jellyai.account.OwnerFence fence) { this(jdbc); gate=fence; }
    public Timelines(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void createFor(UUID owner) {
        jdbc.sql("INSERT INTO timeline (id, owner) VALUES (?, ?)").params(UUID.randomUUID(), owner).update();
    }

    public boolean existsFor(UUID owner) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM timeline WHERE owner = ?)")
                .param(owner).query(Boolean.class).single();
    }

    public record Item(UUID id, UUID turnId, long seq, String role, String text,
                       java.time.Instant createdAt, UUID attemptId, String attemptStatus,
                       java.util.List<Object> citations) {}
    public record Page(java.util.List<Item> items, String nextCursor) {}

    public Page history(UUID owner, int limit, String before) {
        return gate.withOwner(owner,()->readHistory(owner,limit,before));
    }
    private Page readHistory(UUID owner,int limit,String before) {
        var timeline = jdbc.sql("SELECT id FROM timeline WHERE owner=?").param(owner)
                .query(UUID.class).optional().orElseThrow(() -> new ConversationFault(503,"OWNER_STATE_INVALID"));
        long upper = before == null ? Long.MAX_VALUE : decode(owner, timeline, before);
        var rows = jdbc.sql("""
                SELECT m.id,m.turn_id,m.seq,m.role,m.content,m.created_at,a.id,a.status
                FROM message m
                JOIN message root ON root.owner=m.owner AND root.timeline=m.timeline
                    AND root.turn_id=m.turn_id AND root.role='USER'
                JOIN evidence e ON e.owner=root.owner AND e.message_id=root.id AND e.state<>'PURGED' AND e.metadata_visible
                JOIN LATERAL (
                    SELECT id,status FROM attempt
                    WHERE owner=m.owner AND timeline=m.timeline AND turn_id=m.turn_id
                      AND (m.role='USER' OR (id=m.attempt_id AND status='COMPLETED'))
                    ORDER BY ordinal DESC LIMIT 1
                ) a ON true
                WHERE m.owner=? AND m.timeline=? AND m.seq<? AND NOT EXISTS (SELECT 1 FROM attempt x WHERE x.owner=m.owner AND x.id=m.attempt_id AND x.privacy_invalid)
                ORDER BY m.seq DESC LIMIT ?
                """).params(owner,timeline,upper,limit+1)
                .query((rs,n) -> new Item(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),
                        rs.getLong(3),rs.getString(4),rs.getString(5),rs.getTimestamp(6).toInstant(),
                        rs.getObject(7,UUID.class),rs.getString(8),"ASSISTANT".equals(rs.getString(4))
                            ?PublishedSources.read(jdbc,owner,rs.getObject(7,UUID.class)):java.util.List.of())).list();
        var items = new java.util.ArrayList<>(rows.subList(0,Math.min(limit,rows.size())));
        java.util.Collections.reverse(items);
        return new Page(items,rows.size()>limit ? encode(owner,timeline,items.get(0).seq()) : null);
    }

    // Process lifetime matches in-memory sessions. Restart requires a fresh first page.
    private final java.security.SecureRandom random = new java.security.SecureRandom();
    private final javax.crypto.SecretKey key = new javax.crypto.spec.SecretKeySpec(random.generateSeed(32),"AES");
    private String encode(UUID owner, UUID timeline, long seq) {
        try {
            var cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(javax.crypto.Cipher.ENCRYPT_MODE,key);
            var payload = java.nio.ByteBuffer.allocate(40).putLong(owner.getMostSignificantBits())
                    .putLong(owner.getLeastSignificantBits()).putLong(timeline.getMostSignificantBits())
                    .putLong(timeline.getLeastSignificantBits()).putLong(seq);
            var bytes = java.nio.ByteBuffer.allocate(68).put(cipher.getIV()).put(cipher.doFinal(payload.array()));
            return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.array());
        } catch(java.security.GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    private long decode(UUID owner, UUID timeline, String cursor) {
        if(cursor.length()!=91) throw new IllegalArgumentException();
        var bytes = java.util.Base64.getUrlDecoder().decode(cursor);
        if(!java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).equals(cursor))
            throw new IllegalArgumentException();
        try {
            var cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(javax.crypto.Cipher.DECRYPT_MODE,key,new javax.crypto.spec.GCMParameterSpec(128,bytes,0,12));
            var data = java.nio.ByteBuffer.wrap(cipher.doFinal(bytes,12,56));
            if(!owner.equals(new UUID(data.getLong(),data.getLong())) ||
               !timeline.equals(new UUID(data.getLong(),data.getLong()))) throw new ConversationFault(404,"NOT_FOUND");
            return data.getLong();
        } catch(javax.crypto.AEADBadTagException e) { throw new IllegalArgumentException(); }
          catch(java.security.GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
}
