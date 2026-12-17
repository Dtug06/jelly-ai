package com.jellyai.evidence;
import com.jellyai.account.OwnerPolicies;
import com.jellyai.conversation.ConversationBodies;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
/** Evidence owns purpose-specific metadata, authorized consume and outcome updates. No raw scan. */
public final class SynthesisSources {
 public record Meta(UUID id,UUID owner,long sequence,UUID message,Instant observed,String state,boolean ingest,boolean excluded,long revision,boolean metadataVisible){}
 private final JdbcClient jdbc;
 private final OwnerPolicies policies;
 private final ConversationBodies conversation;
 public SynthesisSources(JdbcClient jdbc,OwnerPolicies policies){this.jdbc=jdbc;this.policies=policies;this.conversation=new ConversationBodies(jdbc);}
 public Optional<Meta> lock(UUID owner,long sequence){
  requireTransaction();
  return jdbc.sql("SELECT e.* FROM evidence e JOIN message m ON m.owner=e.owner AND m.id=e.message_id AND m.role='USER' WHERE e.owner=? AND e.source_seq=? FOR UPDATE OF e")
   .params(owner,sequence).query((r,n)->new Meta(r.getObject("id",UUID.class),r.getObject("owner",UUID.class),r.getLong("source_seq"),r.getObject("message_id",UUID.class),r.getTimestamp("observed_at").toInstant(),r.getString("state"),r.getBoolean("auto_allowed_at_ingest"),r.getBoolean("synthesis_excluded"),r.getLong("eligibility_revision"),r.getBoolean("metadata_visible"))).optional();
 }
 public static String eligibility(Meta source,Instant now){
  if(source.observed()==null||source.observed().isAfter(now))return "INTEGRITY_FAULT";
  if(!source.ingest())return "INGEST_OFF";
  if(!source.state().equals("ACTIVE"))return source.state();
  if(source.excluded())return "EXCLUDED";
  if(!source.observed().isAfter(now.minus(Duration.ofDays(30))))return "EXPIRED";
  return null;
 }
 public Optional<String> consume(Meta expected,Instant now){
  requireTransaction();
  var policy=policies.read(expected.owner());
  if(policy.isEmpty()||!policy.get().autoEnabled()||eligibility(expected,now)!=null)return Optional.empty();
  var current=lock(expected.owner(),expected.sequence());
  if(current.isEmpty()||!current.get().equals(expected))return Optional.empty();
  return conversation.synthesisUser(expected.owner(),expected.message());
 }
 public void outcome(Meta source,String outcome,String reason){
  requireTransaction();
  if(jdbc.sql("UPDATE evidence SET processing_outcome=?,processing_reason=? WHERE owner=? AND id=? AND source_seq=? AND eligibility_revision=? AND processing_outcome='PENDING'")
   .params(outcome,reason,source.owner(),source.id(),source.sequence(),source.revision()).update()!=1)throw new IllegalStateException("Evidence outcome conflict");
 }
 private void requireTransaction(){if(!org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()||org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly())throw new IllegalStateException("Writable source transaction required");}
}
