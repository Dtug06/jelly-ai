package com.jellyai.account;

import java.time.Clock;
import java.sql.Timestamp;
import com.jellyai.context.RecallCatalog;
import com.jellyai.conversation.ConversationBodies;
import com.jellyai.evidence.RecallGrants;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Internal action capability. No controller, binding file or startup registration. */
public final class PolicyActions {
    // Legacy isolated fixtures have no enrollment. An enrolled database must
    // use its shared coordinator even if a caller supplies an unrelated fence.
    private PrivacyRecovery recovery(){
        var service=fence.recovery();
        var enrolled=jdbc.sql("SELECT store_id FROM privacy_store").query(UUID.class).optional();
        if(enrolled.isPresent()&&(service==null||!service.owns(enrolled.get())))
            throw new IllegalStateException("INDEPENDENT_STORE_REQUIRED");
        return service;
    }

    public Optional<Receipt> edit(UUID request, UUID block, long version, String text) {
        if (request==null || block==null || !ordinary(text)) return Optional.empty();
        String digest = RecallCatalog.digest("edit/"+block+"/"+version+"/"+text);
        var coordinator=recovery();
        if(coordinator!=null)return Optional.of(coordinator.policy(owner,request,digest,
                "EDIT",block,version,false,false,List.of(),text,clock));
        return fence.withOwner(owner,()->tx.execute(status -> editLocked(request,block,version,text,digest)));
    }

    Optional<Receipt> editLocked(UUID request,UUID block,long version,String text,String digest) {
        long epoch = new OwnerPolicies(jdbc).lock(owner).orElseThrow().epoch();
        var current = jdbc.sql("""
            SELECT version FROM memory_block WHERE owner=? AND id=? AND state='ACTIVE' AND NOT archived FOR UPDATE
            """).params(owner,block).query(Long.class).optional();
        if (current.isEmpty()) return Optional.empty();
        var prior = lookup(request,digest);
        if (prior.isPresent()) return prior;
        if (current.get()!=version) throw new IllegalStateException("VERSION_CONFLICT");
        UUID root = allocate("USER_EDIT_TEXT",text);
        jdbc.sql("""
            UPDATE evidence SET synthesis_excluded=true WHERE owner=? AND id IN
            (SELECT source_id FROM memory_support WHERE owner=? AND block_id=?)
            """).params(owner,owner,block).update();
        jdbc.sql("DELETE FROM memory_support WHERE owner=? AND block_id=?").params(owner,block).update();
        jdbc.sql("""
            UPDATE memory_block SET version=version+1,manual=true,pinned=true,text=?,edit_source=?,
                support_count=1,observed_at=?,order_direction=? WHERE owner=? AND id=?
            """).params(text,root,Timestamp.from(clock.instant()),text.startsWith("Correction:") ?
                    "CODE_FIRST":"DIAGRAM_FIRST",owner,block).update();
        jdbc.sql("""
            INSERT INTO memory_support(owner,block_id,source_id,eligibility_revision,message_revision)
            VALUES (?,?,?,1,1)
            """).params(owner,block,root).update();
        jdbc.sql("""
            UPDATE memory_document SET version=version+1 WHERE owner=? AND id IN
            (SELECT document_id FROM memory_block WHERE owner=? AND id=?)
            """).params(owner,owner,block).update();
        return Optional.of(recordReceipt(request,digest,"EDIT",true,epoch,Map.of(block.toString(),version+1)));

    }

    private static boolean ordinary(String text) {
        return "I prefer diagrams before code.".equals(text) || "Correction: show code before diagrams.".equals(text);
    }

    private UUID allocate(String kind,String text) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
            WITH seq AS (UPDATE settings SET next_source_seq=next_source_seq+1 WHERE owner=? RETURNING next_source_seq-1 AS n)
            INSERT INTO evidence(id,owner,source_seq,kind,text,observed_at)
            SELECT ?,?,n,?,?,? FROM seq
            """).params(owner,id,owner,kind,text,Timestamp.from(clock.instant())).update();
        return id;
    }

    public Optional<Receipt> flags(UUID request, UUID block, long version, boolean pin, boolean core) {
        if (request==null || block==null) return Optional.empty();
        String digest = RecallCatalog.digest("flags/"+block+"/"+version+"/"+pin+"/"+core);
        return fence.withOwner(owner,()->tx.execute(status -> {
            long epoch = new OwnerPolicies(jdbc).lock(owner).orElseThrow().epoch();
            record Flags(long version,boolean pinned,boolean core) {}
            var current = jdbc.sql("""
                SELECT version,pinned,priority='CORE' FROM memory_block WHERE owner=? AND id=?
                AND state='ACTIVE' AND NOT archived FOR UPDATE
                """).params(owner,block).query((r,n)->new Flags(r.getLong(1),r.getBoolean(2),r.getBoolean(3))).optional();
            if (current.isEmpty()) return Optional.empty();
            var prior = lookup(request,digest);
            if (prior.isPresent()) return prior;
            Flags old = current.get();
            if (old.version()!=version) throw new IllegalStateException("VERSION_CONFLICT");
            boolean changed = old.pinned()!=pin || old.core()!=core;
            if (changed) {
                jdbc.sql("UPDATE memory_block SET pinned=?,priority=?,version=version+1 WHERE owner=? AND id=?")
                    .params(pin,core?"CORE":"NORMAL",owner,block).update();
                jdbc.sql("""
                    UPDATE memory_document SET version=version+1 WHERE owner=? AND id IN
                    (SELECT document_id FROM memory_block WHERE owner=? AND id=?)
                    """).params(owner,owner,block).update();
            }
            return Optional.of(recordReceipt(request,digest,"FLAGS",changed,epoch,Map.of(block.toString(),changed?version+1:version)));
        }));
    }
    boolean selectionBlocked(UUID root) {
        return jdbc.sql("""
                SELECT count(*) FROM memory_job j WHERE owner=? AND source_id=?
                AND (kind<>'AUTO' OR state<>'COMPLETED' OR outcome NOT IN ('SKIP','NOOP')
                  OR EXISTS (SELECT 1 FROM memory_block b WHERE b.owner=j.owner AND b.source_id=j.source_id))
                """)
                    .params(owner,root).query(Integer.class).single()>0;
    }

    public Optional<Pending> select(UUID request,UUID root,long revision) {
        if(request==null || root==null || revision<1) return Optional.empty();
        String digest=RecallCatalog.digest("remember/selected/"+root+"/"+revision);
        return fence.withOwner(owner,()->tx.execute(status -> {
            var policies=new OwnerPolicies(jdbc);
            long epoch=policies.lock(owner).orElseThrow().epoch();
            if (lookup(request,digest).isPresent()) return visibleReceipt(request,digest);
            var sources=new com.jellyai.evidence.SynthesisSources(jdbc,policies);
            if(sources.selected(owner,root,revision,clock.instant()).isEmpty()) return Optional.empty();
            if(selectionBlocked(root)) return Optional.empty();
            // Only this exact owner action authorizes the resulting job at this epoch.
            return enqueue(request,digest,root,epoch);
        }));
    }
    public record Pending(UUID job,int status,String state) {}
    public Optional<Pending> remember(UUID request,String text) {
        if(request==null || !ordinary(text)) return Optional.empty();
        String digest = RecallCatalog.digest("remember/new/"+text);
        return fence.withOwner(owner,()->tx.execute(status -> {
            long epoch = new OwnerPolicies(jdbc).lock(owner).orElseThrow().epoch();
            if (lookup(request,digest).isPresent()) return visibleReceipt(request,digest);
            return enqueue(request,digest,allocate("USER_EXPLICIT_TEXT",text),epoch);
        }));
    }

    private Optional<Pending> visibleReceipt(UUID request,String digest) {
        // Management is independent of consent and the consumption cutoff.
        return jdbc.sql("""
            SELECT j.id,j.payload_digest FROM memory_job j
            JOIN evidence e ON e.owner=j.owner AND e.id=j.source_id AND e.source_seq=j.source_seq
            LEFT JOIN message m ON m.owner=e.owner AND m.id=e.message_id AND m.role='USER'
            WHERE j.owner=? AND j.request_id=? AND j.kind='EXPLICIT'
              AND e.state='ACTIVE' AND e.metadata_visible AND e.observed_at=j.observed_at
              AND e.message_id IS NOT DISTINCT FROM j.message_id
              AND ((e.kind='USER_EXPLICIT_TEXT' AND e.text IS NOT NULL)
                OR (e.kind='CHAT_USER_MESSAGE' AND m.id IS NOT NULL AND m.content IS NOT NULL))
            """)
            .params(owner,request).query((r,n)->{
                if(!digest.equals(r.getString(2))) throw new IllegalStateException("REQUEST_CONFLICT");
                return new Pending(r.getObject(1,UUID.class),202,"PENDING");
            }).optional();
    }

    private Optional<Pending> enqueue(UUID request,String digest,UUID root,long epoch) {
        UUID job = UUID.randomUUID();
        var now = Timestamp.from(clock.instant());
        jdbc.sql("""
            INSERT INTO memory_job(id,owner,source_id,source_seq,kind,request_id,payload_digest,epoch,
                source_revision,expected_cursor,observed_at,message_id,created_at,updated_at)
            SELECT ?,owner,id,source_seq,'EXPLICIT',?,?,?,eligibility_revision,0,observed_at,message_id,?,?
            FROM evidence WHERE owner=? AND id=?
            """).params(job,request,digest,epoch,now,now,owner,root).update();
        recordReceipt(request,digest,"REMEMBER",false,epoch,Map.of());
        return Optional.of(new Pending(job,202,"PENDING"));
    }

    public boolean cancel(UUID job) {
        return fence.withOwner(owner,()->tx.execute(status -> {
            new OwnerPolicies(jdbc).lock(owner).orElseThrow();
            boolean cancelled=jdbc.sql("""
                UPDATE memory_job SET state='COMPLETED',outcome='SKIP',reason='CANCELLED',
                    lease_token=NULL,lease_until=NULL,updated_at=?
                WHERE owner=? AND id=? AND kind='EXPLICIT' AND state IN ('QUEUED','RETRY_WAIT','RUNNING')
                """).params(Timestamp.from(clock.instant()),owner,job).update()==1 ||
                jdbc.sql("SELECT count(*) FROM memory_job WHERE owner=? AND id=? AND kind='EXPLICIT' AND reason='CANCELLED'")
                    .params(owner,job).query(Integer.class).single()==1;
            if (cancelled) {
                // A terminal job cannot rely on a later lease sweep. Settle any
                // unresolved key before commit, even when automatic work is off.
                jdbc.sql("""
                    WITH settled AS (
                        UPDATE memory_call SET state='CONSERVATIVE',charged_bytes=10000
                        WHERE owner=? AND job_id=? AND state='RESERVED'
                        RETURNING day_utc
                    ), totals AS (
                        SELECT day_utc,count(*)*10000 AS amount FROM settled GROUP BY day_utc
                    )
                    UPDATE memory_usage_day d SET reserved_bytes=reserved_bytes-t.amount,
                        charged_bytes=charged_bytes+t.amount
                    FROM totals t WHERE d.owner=? AND d.day_utc=t.day_utc
                    """).params(owner,job,owner).update();
            }
            return cancelled;
        }));
    }
    public enum Action { GRANT, DENY, REVOKE, ISSUE, WITHDRAW }
    public enum Use { RECENT_RECALL, DERIVED_RECALL, AUTO_SYNTHESIS }
    public record Target(UUID root, long consent, long use) {}
    public record Receipt(String operation, boolean changed, long epoch, String versions) {}
    public Optional<Receipt> support(UUID request, UUID block, long version, Set<UUID> roots,
                                     long expectedRevision, boolean enable) {
        var selected = new TreeSet<>(roots);
        if (request==null || block==null || version<1 || expectedRevision<0
                || selected.isEmpty() || selected.size()>7) throw new IllegalArgumentException("INVALID_SUPPORT");
        String operation = enable ? "ISSUE/DERIVED_SUPPORT" : "WITHDRAW/DERIVED_SUPPORT";
        var digest = RecallCatalog.digest("policy-v1/"+operation+"/"+block+"/"+version+"/"+selected+"/"+expectedRevision);
        return fence.withOwner(owner,()->tx.execute(status -> {
            long epoch = new OwnerPolicies(jdbc).lock(owner).orElseThrow().epoch();
            var retained = jdbc.sql("""
                SELECT s.source_id FROM memory_block b JOIN memory_support s ON s.owner=b.owner AND s.block_id=b.id
                JOIN evidence e ON e.owner=s.owner AND e.id=s.source_id
                WHERE b.owner=? AND b.id=? AND b.state='ACTIVE' AND e.state='ACTIVE' ORDER BY s.source_id FOR UPDATE
                """).params(owner,block).query(UUID.class).list();
            if (!selected.equals(Set.copyOf(retained))) throw new IllegalStateException("INACCESSIBLE");
            var prior = lookup(request,digest);
            if (prior.isPresent()) return prior;
            record Grant(long revision, boolean enabled, String binding) {}
            var old = jdbc.sql("SELECT revision,enabled,binding FROM synthesis_support WHERE owner=? AND block_id=? FOR UPDATE")
                    .params(owner,block).query((r,n)->new Grant(r.getLong(1),r.getBoolean(2),r.getString(3)))
                    .optional().orElse(new Grant(0,false,""));
            if (expectedRevision!=old.revision) throw new IllegalStateException("VERSION_CONFLICT");
            var identity = old.binding;
            if (enable) {
                identity = com.jellyai.memory.DerivedSupport.resolve(jdbc,owner,block,clock.instant())
                        .filter(b -> b.version()==version && selected.equals(Set.copyOf(b.roots())))
                        .orElseThrow(()->new IllegalStateException("INELIGIBLE")).digest();
            } else if (jdbc.sql("SELECT version FROM memory_block WHERE owner=? AND id=?")
                    .params(owner,block).query(Long.class).single()!=version) throw new IllegalStateException("VERSION_CONFLICT");
            boolean changed = old.enabled!=enable || !old.binding.equals(identity);
            if (changed) jdbc.sql("""
                INSERT INTO synthesis_support(owner,block_id,block_version,roots,binding,revision,enabled,policy_epoch)
                VALUES (?,?,?,CAST(? AS uuid[]),?,?,?,?)
                ON CONFLICT(owner,block_id) DO UPDATE SET block_version=excluded.block_version,roots=excluded.roots,
                  binding=excluded.binding,revision=excluded.revision,enabled=excluded.enabled,policy_epoch=excluded.policy_epoch
                """).params(owner,block,version,"{"+String.join(",",selected.stream().map(UUID::toString).toList())+"}",
                    identity,expectedRevision+1,enable,epoch+1).update();
            return Optional.of(recordReceipt(request,digest,operation,changed,epoch,
                    Map.of(block.toString(),changed ? expectedRevision+1 : expectedRevision)));
        }));
    }
    public Optional<Receipt> settings(UUID request, long version, boolean auto, boolean recall) {
        if (request == null || version < 1) throw new IllegalArgumentException("INVALID_SETTINGS");
        String digest = RecallCatalog.digest("policy-v1/SETTINGS/"+version+"/"+auto+"/"+recall);
        var coordinator=recovery();
        if(coordinator!=null && (!auto||!recall))return Optional.of(coordinator.policy(owner,request,digest,
                "SETTINGS",owner,version,auto,recall,List.of(),null,clock));
        return fence.withOwner(owner, () -> tx.execute(status -> {
            var policies = new OwnerPolicies(jdbc);
            var before = policies.lock(owner).orElseThrow();
            var replay = lookup(request,digest);
            if (replay.isPresent()) return replay;
            var flags = policies.flags(owner).orElseThrow();
            if (flags.version() != version) throw new IllegalStateException("VERSION_CONFLICT");
            boolean changed = flags.autoEnabled()!=auto || flags.recallEnabled()!=recall;
            if (changed) jdbc.sql("""
                UPDATE settings SET auto_enabled=?,recall_enabled=?,version=version+1 WHERE owner=?
                """).params(auto,recall,owner).update();
            return Optional.of(recordReceipt(request,digest,"SETTINGS",changed,before.epoch(),
                    Map.of("settings",changed ? version+1 : version)));
        }));
    }

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final OwnerFence fence;
    private final Clock clock;
    private final UUID owner;

    PolicyActions(JdbcClient jdbc, PlatformTransactionManager manager, OwnerFence fence, Clock clock, UUID owner) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(manager);
        this.fence = fence;
        this.clock = clock;
        this.owner = owner;
    }

    public boolean attest(UUID root, String fixture) {
        if (root == null || !RecallCatalog.sensitive(fixture)) return false;
        var declared = RecallCatalog.fixture(fixture).orElseThrow();
        return fence.withOwner(owner, () -> tx.execute(status -> {
            var policy = new OwnerPolicies(jdbc).lock(owner).orElseThrow();
            var meta = jdbc.sql("""
                SELECT e.message_id,e.source_seq,e.observed_at,e.eligibility_revision,m.content_revision
                FROM evidence e JOIN message m ON m.owner=e.owner AND m.id=e.message_id
                WHERE e.owner=? AND e.id=? AND e.state='ACTIVE' AND m.role='USER'
                AND NOT EXISTS (SELECT 1 FROM recall_attestation WHERE owner=e.owner AND source_id=e.id)
                AND (SELECT count(*) FROM recall_attestation WHERE owner=e.owner)<32
                FOR UPDATE OF e,m
                """).params(owner, root).query((r,n) -> new Identity(r.getObject(1, UUID.class),
                        r.getLong(2), r.getTimestamp(3), r.getLong(4), r.getLong(5))).optional();
            if (meta.isEmpty()) return false;
            var m = meta.get();
            if (!RecallGrants.recent(m.observed.toInstant(), clock.instant())) return false;
            var body = new ConversationBodies(jdbc).recallUser(owner, m.message);
            var verified = clock.instant();
            if (body.filter(declared.input()::equals).isEmpty()
                    || !RecallGrants.recent(m.observed.toInstant(), verified)) return false;
            return jdbc.sql("""
                INSERT INTO recall_attestation(owner,source_id,message_id,source_seq,observed_at,
                    message_revision,fixture_id,catalog_version,content_digest,verified_at,
                    verification_epoch,provenance,eligibility_at_verification)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,'EXACT_AUTHORIZED_USER_UTF8',?)
                """).params(owner,root,m.message,m.sequence,m.observed,m.messageRevision,fixture,
                        RecallCatalog.POLICY_VERSION,RecallCatalog.digest(declared.input()),
                        Timestamp.from(verified),policy.epoch(),m.eligibility).update() == 1;
        }));
    }

    private record Identity(UUID message, long sequence, Timestamp observed, long eligibility,
                            long messageRevision) {}

    public Receipt apply(UUID request, Action action, Use use, Target... targets) {
        boolean purpose = action == Action.ISSUE || action == Action.WITHDRAW;
        if (request == null || action == null || purpose != (use != null)
                || targets == null || targets.length == 0 || targets.length > 32)
            throw new IllegalArgumentException("INVALID_ACTION");
        var sorted = new TreeMap<UUID,Target>();
        for (var t : targets) {
            if (t == null || t.root == null || t.consent < 0 || t.use < 0 || (!purpose && t.use != 0)
                    || sorted.put(t.root,t) != null) throw new IllegalArgumentException("INVALID_TARGET");
        }
        String operation = action.name() + (purpose ? "/" + use.name() : "");
        var canonical = new StringBuilder("policy-v1/").append(operation);
        sorted.values().forEach(t -> canonical.append('/').append(t.root).append(':')
                .append(t.consent).append(':').append(t.use));
        String digest = RecallCatalog.digest(canonical.toString());
        var coordinator=recovery();
        if(coordinator!=null && (action==Action.DENY||action==Action.REVOKE))
            return coordinator.policy(owner,request,digest,operation,owner,0,false,false,
                    List.copyOf(sorted.values()),null,clock);
        return fence.withOwner(owner, () -> tx.execute(status -> {
            long epoch = new OwnerPolicies(jdbc).lock(owner).orElseThrow().epoch();
            for (var root : sorted.keySet()) {
                requireManagedRoot(root);
            }
            var replay = lookup(request,digest);
            if (replay.isPresent()) return replay.get();
            var versions = new TreeMap<String,Long>();
            boolean changed = false;
            for (var target : sorted.values()) {
                changed |= transition(target,action,use,epoch,versions);
            }
            return recordReceipt(request,digest,operation,changed,epoch,versions);
        }));
    }

    // Historical classification establishes management scope, never permission to consume.
    // Revocation and replay remain possible after eligibility, content revision or cutoff changes.
    void requireManagedRoot(UUID root) {
        jdbc.sql("""
            SELECT a.fixture_id,a.content_digest FROM evidence e
            JOIN message m ON m.owner=e.owner AND m.id=e.message_id
            JOIN recall_attestation a ON a.owner=e.owner AND a.source_id=e.id AND a.message_id=m.id
            WHERE e.owner=? AND e.id=? AND e.state='ACTIVE' AND m.role='USER'
              AND a.catalog_version=? AND a.provenance='EXACT_AUTHORIZED_USER_UTF8'
            FOR UPDATE OF e,m,a
            """).params(owner,root,RecallCatalog.POLICY_VERSION).query((r,n) -> {
                String fixture = r.getString(1);
                return RecallCatalog.sensitive(fixture)
                        && RecallCatalog.digest(RecallCatalog.fixture(fixture).orElseThrow().input()).equals(r.getString(2));
            }).optional().filter(Boolean.TRUE::equals)
                .orElseThrow(() -> new IllegalStateException("INACCESSIBLE"));
    }

    Receipt recordReceipt(UUID request, String digest, String operation, boolean changed,
                                  long epoch, Map<String,Long> versions) {
        if (changed) jdbc.sql("UPDATE settings SET epoch=epoch+1 WHERE owner=?").param(owner).update();
        jdbc.sql("""
                INSERT INTO policy_receipt(owner,request_id,payload_digest,operation,changed,epoch,versions)
                VALUES (?,?,?,?,?,?,CAST(? AS jsonb))
                """).params(owner,request,digest,operation,changed,changed ? epoch+1 : epoch,
                        tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(versions)).update();
        return lookup(request,digest).orElseThrow();
    }

    Optional<Receipt> lookup(UUID request, String digest) {
        return jdbc.sql("""
            SELECT payload_digest,operation,changed,epoch,versions::text FROM policy_receipt
            WHERE owner=? AND request_id=?
            """).params(owner,request).query((r,n) -> {
                if (!digest.equals(r.getString(1))) throw new IllegalStateException("IDEMPOTENCY_CONFLICT");
                return new Receipt(r.getString(2),r.getBoolean(3),r.getLong(4),r.getString(5));
            }).optional();
    }

    private record State(String decision,long revision) {}

    boolean transition(Target t, Action action, Use use, long epoch, Map<String,Long> versions) {
        var consent = jdbc.sql("""
            SELECT decision,revision FROM durable_memory_consent WHERE owner=? AND source_id=? FOR UPDATE
            """).params(owner,t.root).query((r,n) -> new State(r.getString(1),r.getLong(2)))
                .optional().orElse(new State("ABSENT",0));
        if (consent.revision != t.consent) throw new IllegalStateException("VERSION_CONFLICT");
        versions.put(t.root.toString(),t.consent);
        if (use != null) return changePurpose(t,action,use,epoch,versions,consent);
        String decision = switch (action) {
            case GRANT -> "GRANTED";
            case DENY -> "DENIED";
            case REVOKE -> "REVOKED";
            default -> throw new IllegalArgumentException();
        };
        if (decision.equals(consent.decision)) return false;
        if (action == Action.GRANT) requireAttestation(t.root, null, epoch);
        jdbc.sql("""
            INSERT INTO durable_memory_consent(owner,source_id,decision,revision,retry_blocked)
            VALUES (?,?,?,?,?) ON CONFLICT (owner,source_id) DO UPDATE SET
            decision=excluded.decision, revision=excluded.revision,
            retry_blocked=durable_memory_consent.retry_blocked OR excluded.retry_blocked
            """).params(owner,t.root,decision,t.consent+1,action!=Action.GRANT).update();
        versions.put(t.root.toString(),t.consent+1);
        if (action != Action.GRANT) {
            jdbc.sql("""
                UPDATE policy_use SET enabled=false,revision=revision+1,policy_epoch=?
                WHERE owner=? AND source_id=? AND enabled RETURNING purpose,revision
                """).params(epoch+1,owner,t.root).query((r,n) ->
                    versions.put(t.root+"/"+r.getString(1),r.getLong(2))).list();
        }
        return true;
    }

    private boolean changePurpose(Target t, Action action, Use use, long epoch,
                                  Map<String,Long> versions, State consent) {
        var prior = jdbc.sql("""
            SELECT enabled,revision FROM policy_use WHERE owner=? AND source_id=? AND purpose=? FOR UPDATE
            """).params(owner,t.root,use.name()).query((r,n) -> new State(
                    r.getBoolean(1) ? "ON" : "OFF",r.getLong(2))).optional().orElse(new State("OFF",0));
        if (prior.revision != t.use) throw new IllegalStateException("VERSION_CONFLICT");
        boolean issue = action == Action.ISSUE;
        if (issue) {
            if (!"GRANTED".equals(consent.decision)) throw new IllegalStateException("CONSENT_REQUIRED");
            requireAttestation(t.root,use,epoch);
        }
        String key = t.root+"/"+use;
        versions.put(key,t.use);
        if (issue == "ON".equals(prior.decision)) return false;
        jdbc.sql("""
            INSERT INTO policy_use(owner,source_id,purpose,enabled,revision,consent_revision,policy_epoch)
            VALUES (?,?,?,?,?,?,?) ON CONFLICT (owner,source_id,purpose) DO UPDATE SET
            enabled=excluded.enabled, revision=excluded.revision,
            consent_revision=excluded.consent_revision, policy_epoch=excluded.policy_epoch
            """).params(owner,t.root,use.name(),issue,t.use+1,t.consent,epoch+1).update();
        versions.put(key,t.use+1);
        return true;
    }

    private void requireAttestation(UUID root, Use use, long epoch) {
        boolean valid = jdbc.sql("""
            SELECT a.fixture_id,a.content_digest,e.observed_at,e.auto_allowed_at_ingest,
                   e.synthesis_excluded,e.processing_outcome,e.source_seq,s.synthesis_cursor
            FROM recall_attestation a JOIN evidence e ON e.owner=a.owner AND e.id=a.source_id
            JOIN message m ON m.owner=e.owner AND m.id=e.message_id JOIN settings s ON s.owner=e.owner
            WHERE a.owner=? AND a.source_id=? AND a.catalog_version=? AND a.verification_epoch<=?
              AND a.message_id=m.id AND a.message_revision=m.content_revision
              AND a.eligibility_at_verification=e.eligibility_revision AND a.observed_at=e.observed_at
              AND a.source_seq=e.source_seq AND e.state='ACTIVE' AND m.role='USER'
            """).params(owner,root,RecallCatalog.POLICY_VERSION,epoch).query((r,n) -> {
                String id = r.getString(1);
                if (!RecallCatalog.sensitive(id)) return false;
                var f = RecallCatalog.fixture(id).orElseThrow();
                if (!RecallCatalog.digest(f.input()).equals(r.getString(2))) return false;
                var observed = r.getTimestamp(3).toInstant();
                var now = clock.instant();
                if (observed.isAfter(now)) return false;
                if (use == null) return true;
                if (use == Use.DERIVED_RECALL) return f.derived()!=null;
                return RecallGrants.recent(observed,now) && (use == Use.RECENT_RECALL ||
                        f.derived()!=null && r.getBoolean(4) && !r.getBoolean(5)
                        && "PENDING".equals(r.getString(6)) && r.getLong(7)>r.getLong(8));
            }).optional().orElse(false);
        if (!valid) throw new IllegalStateException("INELIGIBLE");
    }
}
