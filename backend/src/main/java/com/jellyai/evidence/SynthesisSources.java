package com.jellyai.evidence;
import com.jellyai.account.OwnerPolicies;
import com.jellyai.context.RecallCatalog;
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
 public Optional<RecallCatalog.Fixture> selected(UUID owner,UUID root,long revision,Instant now) {
  requireTransaction();
  return jdbc.sql("""
    SELECT a.fixture_id,a.content_digest,e.observed_at FROM evidence e
    JOIN message m ON m.owner=e.owner AND m.id=e.message_id AND m.role='USER'
    JOIN settings s ON s.owner=e.owner
    JOIN recall_attestation a ON a.owner=e.owner AND a.source_id=e.id
    LEFT JOIN durable_memory_consent c ON c.owner=e.owner AND c.source_id=e.id
    WHERE e.owner=? AND e.id=? AND e.eligibility_revision=? AND e.metadata_visible
      AND e.state='ACTIVE' AND NOT e.synthesis_excluded
      AND a.verification_epoch<=s.epoch AND a.message_revision=m.content_revision
      AND a.message_id=e.message_id AND a.source_seq=e.source_seq AND a.observed_at=e.observed_at
      AND ((a.fixture_id='preference' AND a.catalog_version=? AND e.eligibility_revision=1)
       OR (a.fixture_id='S201-A' AND a.catalog_version=? AND c.decision='GRANTED'
           AND a.eligibility_at_verification=e.eligibility_revision))
    FOR UPDATE OF e
    """).params(owner,root,revision,RecallCatalog.VERSION,RecallCatalog.POLICY_VERSION)
    .query((r,n)->{
     var fixture=RecallCatalog.fixture(r.getString(1)).orElseThrow();
     return RecallGrants.recent(r.getTimestamp(3).toInstant(),now)
        &&RecallCatalog.digest(fixture.input()).equals(r.getString(2))?fixture:null;
    }).optional();
 }
 public Meta explicit(UUID owner,UUID root,long sequence,Instant now) {
  var chat=lock(owner,sequence);
  if(chat.isPresent()){
   var m=chat.get();
   return m.id().equals(root)&&selected(owner,root,m.revision(),now).isPresent()?m:null;
  }
  requireTransaction();
  return jdbc.sql("""
      SELECT observed_at,state,synthesis_excluded,eligibility_revision,metadata_visible FROM evidence
      WHERE owner=? AND id=? AND source_seq=? AND kind='USER_EXPLICIT_TEXT' FOR UPDATE
      """).params(owner,root,sequence).query((r,n)->new Meta(root,owner,sequence,null,
          r.getTimestamp(1).toInstant(),r.getString(2),false,r.getBoolean(3),r.getLong(4),r.getBoolean(5)))
          .optional().orElse(null);
 }
 public String explicitText(Meta s,Instant now) {
  requireTransaction();
  if(s.message()!=null){
   var fixture=selected(s.owner(),s.id(),s.revision(),now);
   if(fixture.isEmpty())return null;
   return conversation.synthesisUser(s.owner(),s.message()).filter(fixture.get().input()::equals).orElse(null);
  }
  return jdbc.sql("""
      SELECT text FROM evidence WHERE owner=? AND id=? AND kind='USER_EXPLICIT_TEXT'
      AND state='ACTIVE' AND metadata_visible AND NOT synthesis_excluded AND eligibility_revision=?
      """).params(s.owner(),s.id(),s.revision()).query(String.class).optional().orElse(null);
 }
 public boolean skipManual(UUID owner,long sequence) {
  requireTransaction();
  return jdbc.sql("""
      UPDATE evidence SET processing_outcome='SKIP',processing_reason='MANUAL_SOURCE'
      WHERE owner=? AND source_seq=? AND kind IN ('USER_EDIT_TEXT','USER_EXPLICIT_TEXT')
      AND NOT auto_allowed_at_ingest AND processing_outcome='PENDING'
      """).params(owner,sequence).update()==1;
 }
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
 public Optional<RecallCatalog.Fixture> authorizedFixture(Meta source, Instant now) {
  requireTransaction();
  if (eligibility(source,now)!=null) return Optional.empty();
  var a = RecallCatalog.fixture("S201-A").orElseThrow();
  boolean authorized = jdbc.sql("""
    SELECT EXISTS (
      SELECT 1 FROM evidence e JOIN message m ON m.owner=e.owner AND m.id=e.message_id
      JOIN settings s ON s.owner=e.owner
      JOIN recall_attestation a ON a.owner=e.owner AND a.source_id=e.id
      JOIN durable_memory_consent c ON c.owner=e.owner AND c.source_id=e.id
      JOIN policy_use u ON u.owner=e.owner AND u.source_id=e.id
      WHERE e.owner=? AND e.id=? AND e.processing_outcome='PENDING'
        AND s.auto_enabled AND e.source_seq>s.synthesis_cursor AND m.role='USER'
        AND a.fixture_id=? AND a.catalog_version=? AND a.content_digest=?
        AND a.message_id=e.message_id AND a.message_revision=m.content_revision
        AND a.source_seq=e.source_seq AND a.observed_at=e.observed_at
        AND a.eligibility_at_verification=e.eligibility_revision
        AND c.decision='GRANTED' AND u.consent_revision=c.revision
        AND u.enabled AND u.purpose='AUTO_SYNTHESIS'
        AND u.policy_epoch BETWEEN a.verification_epoch AND s.epoch)
    """).params(source.owner(),source.id(),a.id(),RecallCatalog.POLICY_VERSION,
            RecallCatalog.digest(a.input())).query(Boolean.class).single();
  return authorized ? Optional.of(a) : Optional.empty();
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
