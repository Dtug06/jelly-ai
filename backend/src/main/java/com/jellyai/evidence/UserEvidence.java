package com.jellyai.evidence;

import com.jellyai.account.OwnerPolicies;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Logical Evidence append boundary; application coordinates the owning transaction. */
@Service
public class UserEvidence {
    public record Append(UUID owner, UUID userMessageId, Instant observedAt,
                         long expectedPolicyEpoch, boolean autoAllowed) {}
    public record Source(UUID id, UUID owner, long sourceSeq, UUID userMessageId,
                         Instant observedAt, String state, boolean autoAllowedAtIngest) {}
    private final JdbcClient jdbc;
    private final OwnerPolicies policies;
    public UserEvidence(JdbcClient jdbc, OwnerPolicies policies) { this.jdbc = jdbc; this.policies = policies; }

    public Source appendChat(Append command) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Evidence append requires a writable application transaction");
        }
        if (command == null || command.owner() == null || command.userMessageId() == null
                || command.observedAt() == null || command.expectedPolicyEpoch() < 1) {
            throw new IllegalArgumentException("Invalid evidence command");
        }
        var policy = policies.lock(command.owner()).orElseThrow(() -> new IllegalArgumentException("Invalid evidence owner"));
        if (policy.epoch() != command.expectedPolicyEpoch() || policy.autoEnabled() != command.autoAllowed()) {
            throw new IllegalArgumentException("Evidence policy changed");
        }
        var existing = jdbc.sql("SELECT * FROM evidence WHERE owner=? AND message_id=?")
                .params(command.owner(), command.userMessageId()).query(UserEvidence::source).optional();
        if (existing.isPresent()) return existing.get();
        var valid = jdbc.sql("SELECT count(*) FROM message WHERE owner=? AND id=? AND role='USER'")
                .params(command.owner(), command.userMessageId()).query(Long.class).single();
        if (valid != 1) throw new IllegalArgumentException("Invalid evidence source");
        long sequence = jdbc.sql("UPDATE settings SET next_source_seq=next_source_seq+1 WHERE owner=? RETURNING next_source_seq-1")
                .param(command.owner()).query(Long.class).single();
        return jdbc.sql("INSERT INTO evidence(id,owner,source_seq,message_id,observed_at,auto_allowed_at_ingest) VALUES (?,?,?,?,?,?) RETURNING *")
                .params(UUID.randomUUID(),command.owner(),sequence,command.userMessageId(),
                        Timestamp.from(command.observedAt()),command.autoAllowed())
                .query(UserEvidence::source).single();
    }

    public List<Source> scanCommitted(UUID owner, long after, int limit) {
        if (owner == null || after < 0 || limit < 1 || limit > 50) {
            throw new IllegalArgumentException("Invalid evidence scan bounds");
        }
        if (TransactionSynchronizationManager.isActualTransactionActive()
                && !TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Committed scan cannot observe an ambient write transaction");
        }
        return jdbc.sql("SELECT * FROM evidence WHERE owner=? AND source_seq>? ORDER BY source_seq LIMIT ?")
                .params(owner,after,limit).query(UserEvidence::source).list();
    }

    public java.util.Optional<Source> chatSource(UUID owner, UUID messageId) {
        return jdbc.sql("SELECT * FROM evidence WHERE owner=? AND message_id=?")
                .params(owner,messageId).query(UserEvidence::source).optional();
    }

    /** Owner-scoped metadata for approved HISTORY_VIEW/CURRENT_INPUT checks, never recall text. */
    public java.util.Optional<Source> lockChatSource(UUID owner, UUID messageId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive() || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("Source lock requires writable application transaction");
        }
        return jdbc.sql("SELECT * FROM evidence WHERE owner=? AND message_id=? FOR UPDATE")
                .params(owner,messageId).query(UserEvidence::source).optional();
    }

    private static Source source(ResultSet rs, int row) throws SQLException {
        return new Source(rs.getObject("id",UUID.class),rs.getObject("owner",UUID.class),rs.getLong("source_seq"),
                rs.getObject("message_id",UUID.class),rs.getTimestamp("observed_at").toInstant(),
                rs.getString("state"),rs.getBoolean("auto_allowed_at_ingest"));
    }
}
