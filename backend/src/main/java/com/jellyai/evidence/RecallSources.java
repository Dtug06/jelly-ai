package com.jellyai.evidence;
import java.time.*;import java.util.*;import org.springframework.jdbc.core.simple.JdbcClient;import com.jellyai.account.OwnerPolicies;import com.jellyai.context.RecallCatalog;
/** CT-03 purpose-authorized metadata only. Never selects a raw USER body. */
public final class RecallSources {
 public record Root(UUID owner,UUID id,UUID message,long sequence,Instant observed,long revision,long messageRevision,String fixture,String catalog,long grantRevision,long grantEpoch,RecallGrants.Purpose purpose){}
 private final JdbcClient jdbc;private final OwnerPolicies policies;
 public RecallSources(JdbcClient jdbc,OwnerPolicies policies){this.jdbc=jdbc;this.policies=policies;}
 public List<Root> authorized(UUID owner,RecallGrants.Purpose purpose,Instant now){
  if(owner==null||purpose==null||now==null)return List.of();var policy=policies.lock(owner).orElse(null);if(policy==null||!policy.recallEnabled())return List.of();
  var rows=jdbc.sql("SELECT e.owner,e.id,e.message_id,e.source_seq,e.observed_at,e.eligibility_revision,m.content_revision,a.fixture_id,a.catalog_version,a.content_digest,a.message_revision AS verified_revision,a.source_seq AS verified_seq,a.observed_at AS verified_observed,a.verification_epoch,g.revision AS grant_revision,g.policy_epoch FROM recall_attestation a JOIN evidence e ON e.owner=a.owner AND e.id=a.source_id AND e.message_id=a.message_id JOIN message m ON m.owner=e.owner AND m.id=e.message_id AND m.role='USER' JOIN recall_grant g ON g.owner=a.owner AND g.source_id=a.source_id WHERE a.owner=? AND g.purpose=? AND g.enabled AND e.state='ACTIVE' ORDER BY e.id LIMIT 33")
   .params(owner,purpose.name()).query((r,n)->{
    var fixture=RecallCatalog.fixture(r.getString("fixture_id")).orElse(null);var observed=r.getTimestamp("observed_at").toInstant();long revision=r.getLong("content_revision");
    if(fixture==null||!RecallCatalog.VERSION.equals(r.getString("catalog_version"))||!RecallCatalog.digest(fixture.input()).equals(r.getString("content_digest"))||revision!=r.getLong("verified_revision")||r.getLong("source_seq")!=r.getLong("verified_seq")||!observed.equals(r.getTimestamp("verified_observed").toInstant())||r.getLong("policy_epoch")>policy.epoch()||r.getLong("policy_epoch")<r.getLong("verification_epoch")||(purpose==RecallGrants.Purpose.RECENT_RECALL&&!RecallGrants.recent(observed,now))||(purpose==RecallGrants.Purpose.DERIVED_RECALL&&fixture.derived()==null))return null;
    return new Root(owner,r.getObject("id",UUID.class),r.getObject("message_id",UUID.class),r.getLong("source_seq"),observed,r.getLong("eligibility_revision"),revision,fixture.id(),RecallCatalog.VERSION,r.getLong("grant_revision"),r.getLong("policy_epoch"),purpose);
   }).list();
  if(rows.size()>32)return List.of();return rows.stream().filter(Objects::nonNull).toList();
 }
 public Optional<String> recentText(Root root,Instant now){
  if(root.purpose()!=RecallGrants.Purpose.RECENT_RECALL||!authorized(root.owner(),root.purpose(),now).contains(root))return Optional.empty();
  return new com.jellyai.conversation.ConversationBodies(jdbc).recallUser(root.owner(),root.message()).filter(RecallCatalog.fixture(root.fixture()).orElseThrow().input()::equals);
 }
}
