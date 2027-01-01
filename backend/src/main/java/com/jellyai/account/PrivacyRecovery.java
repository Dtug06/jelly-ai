package com.jellyai.account;

import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.jellyai.context.RecallCatalog;
import com.jellyai.conversation.ConversationFault;
import tools.jackson.databind.json.JsonMapper;

/** Owner-scoped privacy coordinator. Public commands must resolve their targets before preview. */
public final class PrivacyRecovery {
    public enum Action { REMOVE, FORGET, DELETE_HISTORY, REVOKE, ALLOW, WITHDRAW, SETTINGS, DENY }
    public record Preview(UUID id,UUID owner,Action action,UUID target,long version,long epoch,long expires,
                          List<UUID> roots,List<UUID> blocks,List<UUID> attempts,String binding) {}
    public record Receipt(UUID request,String status,String purge) {}
    private final Map<UUID,Preview> previews=new java.util.concurrent.ConcurrentHashMap<>();
    private record Intent(long sequence,UUID owner,UUID request,Preview scope,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) PolicyChange change) {}
    private record PolicyChange(String operation,String digest,boolean auto,boolean recall,
                                List<PolicyActions.Target> targets,List<Preview> additional) {}

    // Only metadata crosses the durability boundary. The replacement body is live-call-only.
    synchronized PolicyActions.Receipt policy(UUID owner,UUID request,String digest,String operation,
            UUID target,long version,boolean auto,boolean recall,List<PolicyActions.Target> targets,
            String replacement,java.time.Clock clock){
        Objects.requireNonNull(request);
        if(unfinished)throw new IllegalStateException("MANIFEST_PENDING");
        fence.verifyOutside();
        var policy=new PolicyActions(db,tx.getTransactionManager(),fence,clock,owner);
        var result=new java.util.concurrent.atomic.AtomicReference<PolicyActions.Receipt>();
        Intent intent=locked(owner,()->{
            fence.requireOpen(owner);
            long epoch=epoch(owner);
            for(var t:targets)policy.requireManagedRoot(t.root());
            if(operation.equals("EDIT"))check(db.sql("""
                SELECT count(*) FROM memory_block WHERE owner=? AND id=? AND state='ACTIVE' AND NOT archived
                """).params(owner,target).query(Integer.class).single()==1);
            var replay=policy.lookup(request,digest);
            if(replay.isPresent()){result.set(replay.get());return null;}
            check(entries.stream().noneMatch(i->i.owner.equals(owner)&&i.request.equals(request)));
            check(db.sql("SELECT count(*) FROM block_allow_receipt WHERE owner=? AND request_id=?")
                    .params(owner,request).query(Integer.class).single()==0);
            var scopes=new ArrayList<Preview>();
            if(operation.equals("SETTINGS")){
                var flags=new OwnerPolicies(db).flags(owner).orElseThrow();
                if(flags.version()!=version)throw new IllegalStateException("VERSION_CONFLICT");
                if(!(flags.autoEnabled()&&!auto || flags.recallEnabled()&&!recall)){
                    result.set(setFlags(policy,owner,request,digest,version,epoch,auto,recall));
                    return null;
                }
                scopes.add(new Preview(UUID.randomUUID(),owner,Action.SETTINGS,owner,version,epoch,0,
                        List.of(),List.of(),List.of(),flags.autoEnabled()+"/"+flags.recallEnabled()));
            }else if(operation.equals("EDIT")){
                scopes.add(resolve(owner,Action.REMOVE,target,version,UUID.randomUUID(),0));
            }else{
                for(var t:targets){
                    long actual=db.sql("SELECT revision FROM durable_memory_consent WHERE owner=? AND source_id=?")
                            .params(owner,t.root()).query(Long.class).optional().orElse(0L);
                    if(actual!=t.consent())throw new IllegalStateException("VERSION_CONFLICT");
                    scopes.add(resolve(owner,Action.FORGET,t.root(),revision(owner,t.root()),UUID.randomUUID(),0));
                }
            }
            var change=new PolicyChange(operation,digest,auto,recall,targets,List.copyOf(scopes.subList(1,scopes.size())));
            fence.arm(owner);
            return new Intent(entries.size()+1L,owner,request,scopes.getFirst(),change);
        });
        if(intent==null)return result.get();
        persist(intent);
        reconcile(intent,replacement,clock);
        return fence.withOwner(owner,()->policy.lookup(request,digest).orElseThrow());
    }

    private PolicyActions.Receipt setFlags(PolicyActions policy,UUID owner,UUID request,String digest,
            long version,long epoch,boolean auto,boolean recall){
        var flags=new OwnerPolicies(db).flags(owner).orElseThrow();
        check(flags.version()==version);
        boolean changed=flags.autoEnabled()!=auto || flags.recallEnabled()!=recall;
        if(changed)check(db.sql("""
            UPDATE settings SET auto_enabled=?,recall_enabled=?,version=version+1 WHERE owner=? AND version=?
            """).params(auto,recall,owner,version).update()==1);
        return policy.recordReceipt(request,digest,"SETTINGS",changed,epoch,Map.of("settings",changed?version+1:version));
    }

    synchronized AccountSettings.Result profile(UUID owner,AccountSettings.Patch patch,java.time.Clock clock){
        if(unfinished)throw new IllegalStateException("MANIFEST_PENDING");
        fence.verifyOutside();
        var policy=new PolicyActions(db,tx.getTransactionManager(),fence,clock,owner);
        var request=patch.id();
        var digest=patch.digest();
        var result=new java.util.concurrent.atomic.AtomicReference<PolicyActions.Receipt>();
        Intent intent=locked(owner,()->{
            fence.requireOpen(owner);
            long epoch=epoch(owner);
            var prior=policy.lookup(request,digest);
            if(prior.isPresent()){result.set(prior.get());return null;}
            if(entries.stream().anyMatch(i->i.owner.equals(owner)&&i.request.equals(request)) ||
                db.sql("SELECT count(*) FROM block_allow_receipt WHERE owner=? AND request_id=?")
                    .params(owner,request).query(Integer.class).single()!=0)
                throw new ConversationFault(409,"IDEMPOTENCY_CONFLICT");
            var old=AccountSettings.read(db,owner);
            if(old.version()!=patch.expected())throw new ConversationFault(409,"VERSION_CONFLICT");
            var next=patch.apply(old);
            boolean autoOff=old.autoMemoryEnabled()&&!next.autoMemoryEnabled();
            boolean recallOff=old.recallEnabled()&&!next.recallEnabled();
            boolean revokeArea=old.defaultArea()!=null && !old.defaultArea().equals(next.defaultArea());
            if(!autoOff&&!recallOff&&!revokeArea){
                result.set(next.save(db,policy,owner,request,digest,epoch,!old.equals(next),"PROFILE"));
                return null;
            }
            boolean swap=revokeArea && next.defaultArea()!=null;
            if(!old.timezone().equals(next.timezone()) || !old.locale().equals(next.locale())
                || (!old.autoMemoryEnabled()&&next.autoMemoryEnabled()) || (!old.recallEnabled()&&next.recallEnabled())
                || (old.defaultArea()==null && next.defaultArea()!=null) || (swap && patch.values().size()!=1))
                throw new ConversationFault(422,"MIXED_RESTRICTIVE_PATCH");
            // Only negative authority bits cross the independent durability boundary.
            var scope=new Preview(UUID.randomUUID(),owner,Action.SETTINGS,owner,old.version(),epoch,0,
                List.of(),List.of(),List.of(),revokeArea?"CLEAR_AREA":"KEEP_AREA");
            var change=new PolicyChange(swap?"PROFILE_REPLACE":"PROFILE_RESTRICT",digest,
                autoOff,recallOff,List.of(),List.of());
            fence.arm(owner);
            return new Intent(entries.size()+1L,owner,request,scope,change);
        });
        if(intent!=null){
            persist(intent);
            reconcile(intent,(String)patch.values().get("defaultArea"),clock);
            result.set(fence.withOwner(owner,()->policy.lookup(request,digest).orElseThrow()));
        }
        return AccountSettings.result(request,result.get());
    }

    private void enforcePolicy(Intent i,String replacement,java.time.Clock clock){
        var change=i.change;
        var p=i.scope;
        var policy=new PolicyActions(db,tx.getTransactionManager(),fence,clock,i.owner);
        if(change.operation.equals("PROFILE_REPLACE")||change.operation.equals("PROFILE_RESTRICT")){
            var old=AccountSettings.read(db,i.owner);
            check(old.version()==p.version && p.action==Action.SETTINGS && p.target.equals(i.owner));
            boolean swap=change.operation.equals("PROFILE_REPLACE");
            boolean clear=p.binding.equals("CLEAR_AREA");
            check((clear||p.binding.equals("KEEP_AREA")) && (!swap||clear));
            boolean partial=swap&&clock==null;
            String area=clear?(partial?null:replacement):old.defaultArea();
            var next=new AccountSettings(old.version(),old.timezone(),old.locale(),area,
                old.autoMemoryEnabled()&&!change.auto,old.recallEnabled()&&!change.recall);
            next.save(db,policy,i.owner,i.request,change.digest,p.epoch,!old.equals(next),
                partial?"RECOVERED_RESTRICTIVE_ONLY":"PROFILE");
            return;
        }
        if(change.operation.equals("SETTINGS")){
            var flags=new OwnerPolicies(db).flags(i.owner).orElseThrow();
            check(p.binding.equals(flags.autoEnabled()+"/"+flags.recallEnabled()));
            boolean live=clock!=null;
            setFlags(policy,i.owner,i.request,change.digest,p.version,p.epoch,
                change.auto&&(live||flags.autoEnabled()),change.recall&&(live||flags.recallEnabled()));
            return;
        }
        revalidate(p);
        if(change.operation.equals("EDIT")){
            if(replacement!=null){
                policy.editLocked(i.request,p.target,p.version,replacement,change.digest).orElseThrow();
                invalidate(p);
            }else{
                // Old backup lacks the replacement. Suppress the obsolete version and exclude its roots.
                restrict(p);
                policy.recordReceipt(i.request,change.digest,"EDIT_RESTRICTED",true,p.epoch,Map.of());
            }
            return;
        }
        for(var other:change.additional)revalidate(other);
        var versions=new TreeMap<String,Long>();
        boolean changed=false;
        for(var target:change.targets){
            policy.requireManagedRoot(target.root());
            changed|=policy.transition(target,PolicyActions.Action.valueOf(change.operation),null,p.epoch,versions);
        }
        if(changed){
            suppress(p);
            for(var other:change.additional)suppress(other);
        }
        policy.recordReceipt(i.request,change.digest,change.operation,changed,p.epoch,versions);
    }

    private boolean unfinished;

    private void persist(Intent i){
        unfinished=true;
        hook.accept("ARMED");
        journal.append(store,json.writeValueAsString(i));
        entries.add(i);
        hook.accept("INTENT");
    }


    public Preview preview(UUID owner,Action action,UUID target,long version) {
        check(action!=Action.SETTINGS);
        return fence.withOwner(owner,()->tx.execute(status->{
            var p=resolve(owner,action,target,version,UUID.randomUUID(),System.currentTimeMillis()+120000);
            previews.values().removeIf(old->old.expires<System.currentTimeMillis());
            previews.put(p.id,p);
            return p;
        }));
    }

    private Preview resolve(UUID owner,Action action,UUID target,long version,UUID id,long expiry){
        long epoch=epoch(owner);
        if(action==Action.DENY)check(db.sql("""
            SELECT count(*) FROM evidence e JOIN message m ON m.owner=e.owner AND m.id=e.message_id
            LEFT JOIN recall_attestation a ON a.owner=e.owner AND a.source_id=e.id
            LEFT JOIN durable_memory_consent c ON c.owner=e.owner AND c.source_id=e.id
            WHERE e.owner=? AND e.id=? AND e.state='ACTIVE' AND e.metadata_visible AND m.role='USER'
            AND (c.decision IS NULL OR c.decision='REVOKED')
            AND (a.fixture_id IN ('S201-A','S201-B') OR (a.fixture_id IS NULL AND
                CASE WHEN e.observed_at<=now() AND e.observed_at>now()-interval '30 days' THEN m.content IN (?,?) ELSE false END))
            """).params(owner,target,com.jellyai.context.RecallCatalog.fixture("S201-A").orElseThrow().input(),
                    com.jellyai.context.RecallCatalog.fixture("S201-B").orElseThrow().input()).query(Integer.class).single()==1);
        if(action==Action.REVOKE)check(db.sql("""
            SELECT count(*) FROM durable_memory_consent WHERE owner=? AND source_id=? AND decision='GRANTED'
            """).params(owner,target).query(Integer.class).single()==1);
        boolean byBlock=action==Action.REMOVE||action==Action.ALLOW||action==Action.WITHDRAW;
        List<UUID> roots;
        List<UUID> blocks;
        if(byBlock){
            check(db.sql("""
                SELECT count(*) FROM memory_block WHERE owner=? AND id=? AND version=? AND state='ACTIVE' AND NOT archived
                """).params(owner,target,version).query(Integer.class).single()==1);
            roots=db.sql("SELECT source_id FROM memory_support WHERE owner=? AND block_id=? ORDER BY source_id")
                .params(owner,target).query(UUID.class).list();
            blocks=List.of(target);
        }else{
            if(action==Action.DELETE_HISTORY){
                check(db.sql("""
                    SELECT count(*) FROM evidence WHERE owner=? AND id=? AND metadata_visible
                    AND kind='CHAT_USER_MESSAGE' AND state IN ('ACTIVE','SUPPRESSED') AND eligibility_revision=?
                    """).params(owner,target,version).query(Integer.class).single()==1);
            }else check(revision(owner,target)==version);
            roots=List.of(target);
            blocks=db.sql("""
                SELECT block_id FROM memory_support WHERE owner=? AND source_id=? ORDER BY block_id
                """).params(owner,target).query(UUID.class).list();
        }
        check(!roots.isEmpty());
        if(action==Action.ALLOW)eligibleForAllow(owner,target,roots);
        var identity=new ArrayList<String>();
        var attempts=new TreeSet<UUID>();
        for(UUID root:roots){
            identity.add(db.sql("""
                SELECT jsonb_build_array(e.id,e.eligibility_revision,e.state,e.metadata_visible,
                    e.message_id,m.content_revision,e.synthesis_excluded,c.revision)::text
                FROM evidence e LEFT JOIN message m ON m.owner=e.owner AND m.id=e.message_id
                LEFT JOIN durable_memory_consent c ON c.owner=e.owner AND c.source_id=e.id
                WHERE e.owner=? AND e.id=?
                """).params(owner,root).query(String.class).single());
            if(!byBlock)attempts.addAll(db.sql("""
                SELECT attempt_id FROM attempt_evidence WHERE owner=? AND evidence_id=?
                UNION SELECT attempt_id FROM attempt_memory_root WHERE owner=? AND source_id=?
                UNION SELECT a.id FROM attempt a JOIN message m ON m.owner=a.owner AND m.turn_id=a.turn_id
                JOIN evidence e ON e.owner=m.owner AND e.message_id=m.id WHERE e.owner=? AND e.id=?
                """).params(owner,root,owner,root,owner,root).query(UUID.class).list());
        }
        for(UUID block:blocks){
            identity.addAll(db.sql("""
                SELECT jsonb_build_array(b.id,b.version,b.state,b.document_id,d.version,
                    s.source_id,s.eligibility_revision,s.message_revision)::text
                FROM memory_block b JOIN memory_document d ON d.owner=b.owner AND d.id=b.document_id
                JOIN memory_support s ON s.owner=b.owner AND s.block_id=b.id
                WHERE b.owner=? AND b.id=? ORDER BY s.source_id
                """).params(owner,block).query(String.class).list());
            attempts.addAll(db.sql("SELECT attempt_id FROM attempt_memory_root WHERE owner=? AND block_id=?")
                .params(owner,block).query(UUID.class).list());
        }
        return new Preview(id,owner,action,target,version,epoch,expiry,List.copyOf(roots),List.copyOf(blocks),
            List.copyOf(attempts),RecallCatalog.digest(identity.toString()));
    }

    private void revalidate(Preview p){
        check(p.equals(resolve(p.owner,p.action,p.target,p.version,p.id,p.expires)));
    }

    // Intrinsic eligibility is independent of the owner's global recall switch.
    private void eligibleForAllow(UUID owner,UUID block,List<UUID> roots){
        var ids=db.sql("""
            SELECT source_id,fixture_id,catalog_version,content_digest FROM eligible_block_root v
            WHERE v.owner=? AND v.block_id=?
              AND NOT EXISTS (SELECT 1 FROM memory_order_change c WHERE c.owner=v.owner
                AND (c.earlier_source=v.source_id OR c.earlier=v.block_id OR
                     (c.protected_conflict AND c.later=v.block_id)))
            ORDER BY source_id
            """).params(owner,block).query((r,n)->{
                String id=r.getString(2);
                var fixture=RecallCatalog.fixture(id).orElseThrow();
                check(fixture.derived()!=null&&RecallCatalog.digest(fixture.input()).equals(r.getString(4)));
                check((RecallCatalog.sensitive(id)?RecallCatalog.POLICY_VERSION:RecallCatalog.VERSION).equals(r.getString(3)));
                return r.getObject(1,UUID.class);
            }).list();
        check(ids.equals(roots));
    }

    private void bind(Preview p,boolean enable){
        db.sql("""
            INSERT INTO block_recall(owner,block_id,version,policy_epoch,enabled) VALUES (?,?,?,?,?)
            ON CONFLICT(owner,block_id) DO UPDATE SET version=excluded.version,
                policy_epoch=excluded.policy_epoch,enabled=excluded.enabled
            """).params(p.owner,p.target,p.version,p.epoch+1,enable).update();
        db.sql("DELETE FROM block_permission_root WHERE owner=? AND block_id=?").params(p.owner,p.target).update();
        if(!enable)return;
        var ids=p.roots;
        check(db.sql("""
            INSERT INTO block_permission_root SELECT owner,block_id,source_id,binding FROM eligible_block_root
            WHERE owner=? AND block_id=?
            """).params(p.owner,p.target).update()==ids.size());
    }

    public synchronized Receipt apply(UUID owner,UUID request,UUID preview){
        Objects.requireNonNull(request);
        if(unfinished)throw new IllegalStateException("MANIFEST_PENDING");
        fence.verifyOutside();
        Intent i=locked(owner,()->{
            epoch(owner);
            var allowed=db.sql("SELECT preview_id FROM block_allow_receipt WHERE owner=? AND request_id=?")
                .params(owner,request).query(UUID.class).optional();
            if(allowed.isPresent()){
                check(allowed.get().equals(preview));
                return null;
            }
            for(Intent old:entries)if(old.owner.equals(owner)&&old.request.equals(request)){
                check(old.scope.id.equals(preview));
                return old;
            }
            fence.requireOpen(owner);
            var p=previews.get(preview);
            if(p==null||!p.owner.equals(owner))throw new IllegalStateException("INACCESSIBLE");
            check(p.expires>System.currentTimeMillis());
            revalidate(p);
            if(p.action==Action.ALLOW){
                bind(p,true);
                db.sql("UPDATE settings SET epoch=epoch+1 WHERE owner=?").param(owner).update();
                db.sql("INSERT INTO block_allow_receipt VALUES (?,?,?)").params(owner,request,p.id).update();
                return null;
            }
            fence.arm(owner);
            return new Intent(entries.size()+1L,owner,request,p,null);
        });
        if(i==null||entries.contains(i))return receipt(owner,request);
        persist(i);
        reconcile(i);
        return receipt(owner,request);
    }

    // Minimal authenticated status only. A pending owner barrier must still block every projection.
    public synchronized Receipt statusOnly(UUID owner,UUID request){
        try { fence.requireVerified();fence.verifyOutside(); }
        catch(IllegalStateException unavailable){throw new ConversationFault(503,"OWNER_STATE_INVALID");}
        if(store==null || db.sql("SELECT count(*) FROM account WHERE id=? AND status='ACTIVE'")
                .param(owner).query(Integer.class).single()!=1)throw new ConversationFault(503,"OWNER_STATE_INVALID");
        if(entries.stream().noneMatch(i->i.owner.equals(owner)&&i.request.equals(request))
                &&db.sql("SELECT count(*) FROM block_allow_receipt WHERE owner=? AND request_id=?")
                .params(owner,request).query(Integer.class).single()==0)throw new ConversationFault(404,"NOT_FOUND");
        return receipt(owner,request);
    }

    public Receipt receipt(UUID owner,UUID request){
        if(db.sql("""
            SELECT count(*) FROM block_allow_receipt r JOIN account a ON a.id=r.owner AND a.status='ACTIVE'
            WHERE r.owner=? AND r.request_id=?
            """).params(owner,request).query(Integer.class).single()==1)return new Receipt(request,"EFFECTIVE","NONE");
        return db.sql("""
            SELECT CASE WHEN r.status='EFFECTIVE' THEN r.status ELSE 'PENDING' END,purge FROM privacy_receipt r JOIN account a ON a.id=r.owner AND a.status='ACTIVE'
            WHERE r.owner=? AND request_id=?
            """).params(owner,request)
            .query((r,n)->new Receipt(request,r.getString(1),r.getString(2))).optional()
            .orElseGet(()->{
                check(db.sql("SELECT count(*) FROM account WHERE id=? AND status='ACTIVE'").param(owner).query(Integer.class).single()==1);
                check(entries.stream().anyMatch(i->i.owner.equals(owner)&&i.request.equals(request)));
                return new Receipt(request,"PENDING","NONE");
            });
    }

    private void restrict(Preview p){
        if(p.action==Action.WITHDRAW){
            bind(p,false);
            invalidate(p);
            return;
        }
        boolean revoke=p.action==Action.REVOKE||p.action==Action.DENY;
        if(revoke){
            if(p.action==Action.DENY)check(db.sql("""
                INSERT INTO durable_memory_consent(owner,source_id,decision,revision,retry_blocked)
                VALUES (?,?,'DENIED',1,true) ON CONFLICT(owner,source_id) DO UPDATE
                SET decision='DENIED',revision=durable_memory_consent.revision+1,retry_blocked=true
                """).params(p.owner,p.target).update()==1);
            else check(db.sql("""
                UPDATE durable_memory_consent SET decision='REVOKED',retry_blocked=true,revision=revision+1
                WHERE owner=? AND source_id=? AND decision='GRANTED'
                """).params(p.owner,p.target).update()==1);
            db.sql("UPDATE policy_use SET enabled=false,revision=revision+1,policy_epoch=? WHERE owner=? AND source_id=? AND enabled")
                .params(p.epoch+1,p.owner,p.target).update();
        }
        boolean remove=p.action==Action.REMOVE;
        boolean delete=p.action==Action.DELETE_HISTORY;
        for(UUID root:p.roots){
            if(revoke)continue;
            if(remove) db.sql("UPDATE evidence SET synthesis_excluded=true WHERE owner=? AND id=?").params(p.owner,root).update();
            else check(db.sql("""
                UPDATE evidence SET state='SUPPRESSED',synthesis_excluded=true,metadata_visible=?,
                    eligibility_revision=eligibility_revision+1 WHERE owner=? AND id=?
                """).params(!delete,p.owner,root).update()==1);
        }
        suppress(p);
    }

    private void suppress(Preview p){
        for(UUID block:p.blocks){
            db.sql("UPDATE memory_block SET state='SUPPRESSED',version=version+1 WHERE owner=? AND id=?")
                .params(p.owner,block).update();
            db.sql("""
                UPDATE memory_document d SET title='Memory',aliases='[]',version=version+1,
                  archived=NOT EXISTS(SELECT 1 FROM memory_block b WHERE b.owner=d.owner AND b.document_id=d.id
                      AND b.state='ACTIVE' AND NOT b.archived)
                WHERE owner=? AND id=(SELECT document_id FROM memory_block WHERE owner=? AND id=?)
                """).params(p.owner,p.owner,block).update();
        }
        invalidate(p);
    }

    private void invalidate(Preview p){
        for(UUID attempt:p.attempts)db.sql("UPDATE attempt SET privacy_invalid=true WHERE owner=? AND id=?")
            .params(p.owner,attempt).update();
    }

    // Durable PENDING is replayed by recover() before serving. Keep only retry timing in memory.
    private record Retry(long first,long due,long seconds){}
    private final Map<Long,Retry> retries=new HashMap<>();
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(PrivacyRecovery.class);

    synchronized void retryDue(){
        if(retries.isEmpty())return;
        long now=System.nanoTime();
        for(var item:Map.copyOf(retries).entrySet()){
            if(now-item.getValue().due()<0)continue;
            var intent=entries.get(Math.toIntExact(item.getKey()-1));
            try { purge(intent.owner,intent.request); }
            catch(RuntimeException failed){ /* purge schedules the next attempt without logging payloads. */ }
        }
    }

    public synchronized void purge(UUID owner,UUID request){
        Intent i=entries.stream().filter(x->x.owner.equals(owner)&&x.request.equals(request)).findFirst().orElseThrow();
        check(i.scope.action==Action.DELETE_HISTORY);
        try {
            fence.requireOpen(owner);
            fence.verifyOutside();
            purgeInternal(i);
            retries.remove(i.sequence);
        }catch(RuntimeException failure){
            long now=System.nanoTime();
            var old=retries.get(i.sequence);
            long seconds=old==null?1:Math.min(3600,old.seconds()*2);
            long first=old==null?now:old.first();
            retries.put(i.sequence,new Retry(first,now+seconds*1_000_000_000L,seconds));
            if(old==null || now-first>=java.time.Duration.ofHours(23).toNanos())
                LOG.error("PRIVACY_PURGE_PENDING");
            throw failure;
        }
    }

    private void purgeInternal(Intent i){
        UUID owner=i.owner,request=i.request;
        locked(owner,()->{
            epoch(owner);
            var r=receipt(owner,request);
            check(r.status.equals("EFFECTIVE"));
            if(r.purge.equals("VERIFIED"))return null;
            var root=i.scope.target;
            db.sql("""
                UPDATE message SET content='' WHERE owner=? AND id=(SELECT message_id FROM evidence WHERE owner=? AND id=?)
                """).params(owner,owner,root).update();
            check(db.sql("UPDATE evidence SET state='PURGED',text=NULL WHERE owner=? AND id=? AND NOT metadata_visible")
                .params(owner,root).update()==1);
            for(UUID b:i.scope.blocks)check(db.sql("UPDATE memory_block SET text='' WHERE owner=? AND id=? AND state='SUPPRESSED'")
                .params(owner,b).update()==1);
            for(UUID a:i.scope.attempts)db.sql("UPDATE message SET content='' WHERE owner=? AND attempt_id=?").params(owner,a).update();
            check(db.sql("""
                SELECT count(*) FROM evidence e LEFT JOIN message m ON m.owner=e.owner AND m.id=e.message_id
                WHERE e.owner=? AND e.id=? AND e.state='PURGED' AND e.text IS NULL AND coalesce(m.content,'')=''
                """).params(owner,root).query(Integer.class).single()==1);
            for(UUID b:i.scope.blocks)check(db.sql("SELECT count(*) FROM memory_block WHERE owner=? AND id=? AND text=''")
                .params(owner,b).query(Integer.class).single()==1);
            db.sql("UPDATE privacy_receipt SET purge='VERIFIED' WHERE owner=? AND request_id=?").params(owner,request).update();
            return null;
        });
    }
    private final JdbcClient db;
    private final OwnerFence fence;
    private final TransactionTemplate tx;
    private final PrivacyJournal journal;
    private final Consumer<String> hook;
    private final JsonMapper json=JsonMapper.builder().build();
    private volatile UUID store;
    boolean owns(UUID id){return id.equals(store);}
    private final List<Intent> entries=new java.util.concurrent.CopyOnWriteArrayList<>();
    private final Set<Long> completed=new HashSet<>();

    public PrivacyRecovery(DataSource ds, OwnerFence fence, Path journal, Path watermark, Consumer<String> hook) {
        db=JdbcClient.create(ds);
        this.fence=fence;
        tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        this.journal=new PrivacyJournal(journal,watermark);
        this.hook=hook;
        fence.startup();
        fence.attach(this);
    }

    private static void check(boolean ok){
        if(!ok)throw new IllegalStateException("PRIVACY_CONFLICT");
    }

    // Provisioned exactly once by the synthetic harness, never as fallback on startup.
    public synchronized void initialize(){
        check(db.sql("SELECT count(*) FROM privacy_store").query(Integer.class).single()==0);
        store=UUID.randomUUID();
        journal.initialize(store);
        db.sql("INSERT INTO privacy_store(store_id) VALUES (?)").param(store).update();
        recover();
    }

    private <T>T locked(UUID owner,Supplier<T> work){
        return fence.internal(owner,()->tx.execute(status->work.get()));
    }

    private long epoch(UUID owner){
        return new OwnerPolicies(db).lock(owner).orElseThrow(()->new IllegalStateException("INACCESSIBLE")).epoch();
    }

    private long revision(UUID owner,UUID root){
        return db.sql("""
            SELECT eligibility_revision FROM evidence WHERE owner=? AND id=?
              AND metadata_visible AND state='ACTIVE' FOR UPDATE
            """).params(owner,root).query(Long.class).single();
    }

    public synchronized void forget(UUID owner,UUID request,UUID root){
        for(Intent old:entries)if(old.owner.equals(owner)&&old.request.equals(request)){
            check(old.change==null && old.scope.action==Action.FORGET && old.scope.target.equals(root));
            apply(owner,request,old.scope.id);
            return;
        }
        apply(owner,request,preview(owner,Action.FORGET,root,revision(owner,root)).id);
    }

    public synchronized void recover(){
        fence.startup();
        store=db.sql("SELECT store_id FROM privacy_store").query(UUID.class).single();
        entries.clear();
        retries.clear();
        completed.clear();
        for(String line:journal.verify(store)){
            if(line.startsWith("ACK/")){
                check(line.equals("ACK/"+entries.size())&&!entries.isEmpty()&&completed.add((long)entries.size()));
            }else{
                Intent i=json.readValue(line,Intent.class);
                check(i.sequence==entries.size()+1L&&completed.size()==entries.size());
                entries.add(i);
            }
        }
        check(db.sql("SELECT coalesce(max(sequence),0) FROM privacy_receipt").query(Long.class).single()<=entries.size());
        for(Intent i:entries){
            reconcile(i);
            if(i.scope.action==Action.DELETE_HISTORY)purgeInternal(i);
        }
        journal.verify(store);
        fence.watch(()->{
            try {journal.current(store);}
            catch(RuntimeException failure){fence.startup();throw failure;}
        });
        unfinished=false;
        fence.verified();
    }

    private void reconcile(Intent i){reconcile(i,null,null);}

    private void reconcile(Intent i,String replacement,java.time.Clock clock){
        String digest=RecallCatalog.digest(json.writeValueAsString(i));
        locked(i.owner,()->{
            long current=epoch(i.owner);
            var prior=db.sql("SELECT digest FROM privacy_receipt WHERE owner=? AND request_id=? AND sequence=?")
                .params(i.owner,i.request,i.sequence).query(String.class).optional();
            if(prior.isPresent()){check(prior.get().equals(digest));return null;}
            check(current==i.scope.epoch && i.owner.equals(i.scope.owner));
            if(i.change!=null)enforcePolicy(i,replacement,clock);
            else {
                revalidate(i.scope);
                restrict(i.scope);
                db.sql("UPDATE settings SET epoch=epoch+1 WHERE owner=?").param(i.owner).update();
            }
            db.sql("""
                INSERT INTO privacy_receipt(owner,request_id,sequence,digest,operation,status,purge)
                VALUES (?,?,?,?,?,'MANIFEST_PENDING',?)
                """).params(i.owner,i.request,i.sequence,digest,i.change==null?i.scope.action.name():i.change.operation,i.scope.action==Action.DELETE_HISTORY?"PENDING":"NONE").update();
            hook.accept("BEFORE_COMMIT");
            return null;
        });
        hook.accept("COMMIT");
        if(!completed.contains(i.sequence)){
            journal.append(store,"ACK/"+i.sequence);
            completed.add(i.sequence);
        }
        hook.accept("ACK");
        journal.verify(store);
        locked(i.owner,()->{
            check(db.sql("""
                UPDATE privacy_receipt SET status='EFFECTIVE' WHERE owner=? AND request_id=? AND digest=?
                """).params(i.owner,i.request,digest).update()==1);
            hook.accept("BEFORE_FINAL");
            return null;
        });
        unfinished=false;
        fence.clear(i.owner);
        hook.accept("FINAL");
    }
}
