package com.jellyai.evidence;
import java.time.*;import java.util.*;import com.jellyai.account.*;import com.jellyai.context.RecallCatalog;import com.jellyai.conversation.ConversationBodies;
import org.springframework.jdbc.core.simple.JdbcClient;import org.springframework.transaction.PlatformTransactionManager;import org.springframework.transaction.support.TransactionTemplate;
/** Internal finite synthetic authorization boundary. No public mutation API or reload grants. */
public final class RecallGrants {
 public enum Purpose { RECENT_RECALL, DERIVED_RECALL }
 private final JdbcClient jdbc;private final TransactionTemplate tx;private final OwnerPolicies policies;private final OwnerFence fence;private final Clock clock;
 public RecallGrants(JdbcClient jdbc,PlatformTransactionManager manager,OwnerPolicies policies,OwnerFence fence,Clock clock){this.jdbc=jdbc;tx=new TransactionTemplate(manager);this.policies=policies;this.fence=fence;this.clock=clock;}
 public boolean certify(UUID owner,UUID source,String fixture,Set<Purpose> purposes){
  if(fixture==null||RecallCatalog.sensitive(fixture))return false;
  var declared=RecallCatalog.fixture(fixture).orElse(null);
  if(owner==null||source==null||declared==null||purposes==null||purposes.isEmpty()||purposes.stream().anyMatch(Objects::isNull)||(purposes.contains(Purpose.DERIVED_RECALL)&&declared.derived()==null))return false;
  return Boolean.TRUE.equals(fence.withOwner(owner,()->tx.execute(status->{
   var policy=policies.lock(owner).orElse(null);if(policy==null)return false;
   if(jdbc.sql("SELECT count(*) FROM recall_attestation WHERE owner=?").param(owner).query(Long.class).single()>=32)return false;
   if(jdbc.sql("SELECT count(*) FROM recall_attestation WHERE owner=? AND source_id=?").params(owner,source).query(Long.class).single()!=0)return false;
   var meta=jdbc.sql("SELECT e.*,m.content_revision FROM evidence e JOIN message m ON m.owner=e.owner AND m.id=e.message_id AND m.role='USER' WHERE e.owner=? AND e.id=? FOR UPDATE OF e,m").params(owner,source).query((r,n)->new Meta(r.getObject("message_id",UUID.class),r.getLong("source_seq"),r.getTimestamp("observed_at").toInstant(),r.getString("state"),r.getLong("content_revision"))).optional().orElse(null);
   Instant now=clock.instant();if(meta==null||!meta.state().equals("ACTIVE")||!recent(meta.observed(),now))return false;
   var body=new ConversationBodies(jdbc).recallUser(owner,meta.message()).orElse(null);if(!declared.input().equals(body))return false;
   Instant verified=clock.instant();if(!recent(meta.observed(),verified))return false;
   jdbc.sql("INSERT INTO recall_attestation(owner,source_id,message_id,source_seq,observed_at,message_revision,fixture_id,catalog_version,content_digest,verified_at,verification_epoch,provenance) VALUES (?,?,?,?,?,?,?,?,?,?,?,'EXACT_AUTHORIZED_USER_UTF8')")
    .params(owner,source,meta.message(),meta.sequence(),java.sql.Timestamp.from(meta.observed()),meta.revision(),fixture,RecallCatalog.VERSION,RecallCatalog.digest(body),java.sql.Timestamp.from(verified),policy.epoch()).update();
   long epoch=jdbc.sql("UPDATE settings SET epoch=epoch+1 WHERE owner=? RETURNING epoch").param(owner).query(Long.class).single();
   for(Purpose purpose:purposes)jdbc.sql("INSERT INTO recall_grant(owner,source_id,purpose,enabled,revision,policy_epoch) VALUES (?,?,?,true,1,?)").params(owner,source,purpose.name(),epoch).update();
   return true;
  })));
 }
 private record Meta(UUID message,long sequence,Instant observed,String state,long revision){}
 public static boolean recent(Instant observed,Instant now){return observed!=null&&!observed.isAfter(now)&&observed.isAfter(now.minus(Duration.ofDays(30)));}
  public boolean revoke(UUID owner,UUID source,Purpose purpose){
  if(owner==null||source==null||purpose==null)return false;
  return Boolean.TRUE.equals(fence.withOwner(owner,()->tx.execute(status->{
   if(policies.lock(owner).isEmpty())return false;
   boolean enabled=jdbc.sql("SELECT enabled FROM recall_grant WHERE owner=? AND source_id=? AND purpose=? FOR UPDATE").params(owner,source,purpose.name()).query(Boolean.class).optional().orElse(false);
   if(!enabled)return false;
   long epoch=jdbc.sql("UPDATE settings SET epoch=epoch+1 WHERE owner=? RETURNING epoch").param(owner).query(Long.class).single();
   return jdbc.sql("UPDATE recall_grant SET enabled=false,revision=revision+1,policy_epoch=? WHERE owner=? AND source_id=? AND purpose=? AND enabled").params(epoch,owner,source,purpose.name()).update()==1;
  })));
 }
}
