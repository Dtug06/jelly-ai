package com.jellyai.conversation;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import com.jellyai.account.OwnerPolicies;
import com.jellyai.context.SyntheticContext;
import com.jellyai.evidence.UserEvidence;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Conversation owns its graph; application TX composes Account policy and Evidence ports. */
@Service
public class ConversationStore {
 public record Receipt(UUID turnId,UUID userMessageId,UUID attemptId,String status,String statusUrl){}
 public record MessageView(UUID id,String text,java.time.Instant createdAt){}
 public record AttemptError(String code,boolean retryable){}
 public record Snapshot(UUID attemptId,UUID turnId,String status,MessageView message,AttemptError error,java.util.List<Object> sources){}
 private record Observed(UUID turnId,UUID messageId,String status,String errorCode){}
 private void requireReplayVisible(UUID owner,UUID attempt){
  if(jdbc.sql("SELECT count(*) FROM attempt WHERE owner=? AND id=? AND privacy_invalid")
     .params(owner,attempt).query(Integer.class).single()>0)throw new ConversationFault(404,"NOT_FOUND");
 }
 public Snapshot snapshot(UUID owner,UUID attempt){
  return gate.withOwner(owner,()->guardedsnapshot(owner,attempt));
 }
 private Snapshot guardedsnapshot(UUID owner,UUID attempt){
  requireReplayVisible(owner,attempt);
  return readTx.execute(transaction->{
   if(policies.read(owner).isEmpty() || !jdbc.sql("SELECT EXISTS(SELECT 1 FROM timeline WHERE owner=?)").param(owner).query(Boolean.class).single())throw new ConversationFault(503,"OWNER_STATE_INVALID");
   var observed=jdbc.sql("SELECT a.turn_id,m.id,a.status,a.error_code FROM attempt a JOIN message m ON m.owner=a.owner AND m.turn_id=a.turn_id AND m.role='USER' WHERE a.owner=? AND a.id=?")
    .params(owner,attempt).query((rs,row)->new Observed(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4))).optional().orElseThrow(()->new ConversationFault(404,"NOT_FOUND"));
   var source=evidence.chatSource(owner,observed.messageId()).orElseThrow(()->new ConversationFault(404,"NOT_FOUND"));
   if(source.state().equals("PURGED")||jdbc.sql("SELECT count(*) FROM evidence WHERE owner=? AND id=? AND NOT metadata_visible").params(owner,source.id()).query(Integer.class).single()>0)throw new ConversationFault(404,"NOT_FOUND");
   MessageView message=null;
   if(observed.status().equals("COMPLETED"))message=jdbc.sql("SELECT id,content,created_at FROM message WHERE owner=? AND attempt_id=? AND role='ASSISTANT'").params(owner,attempt)
    .query((rs,row)->new MessageView(rs.getObject(1,UUID.class),rs.getString(2),rs.getTimestamp(3).toInstant())).optional().orElseThrow(()->new IllegalStateException("Completed attempt requires committed message"));
   return new Snapshot(attempt,observed.turnId(),observed.status(),message,observed.status().equals("FAILED")?attemptError(observed.errorCode()):null,
     message==null?java.util.List.of():PublishedSources.read(jdbc,owner,attempt));
  });
 }
 private static AttemptError attemptError(String code){
  return switch(code){
   case "PROVIDER_UNAVAILABLE","INCOMPLETE_OUTPUT","DEADLINE_EXCEEDED","LEASE_EXPIRED" -> new AttemptError(code,true);
   case "BUDGET_EXCEEDED","UNEXPECTED_TOOL_PROPOSAL","INTERNAL_ERROR" -> new AttemptError(code,false);
   default -> throw new IllegalStateException("Invalid persisted attempt error");
  };
 }
 public record Accepted(Receipt receipt,boolean created){}
 private record Existing(UUID turnId,UUID messageId,UUID attemptId,String text,String status){}
 private com.jellyai.account.OwnerFence gate=new com.jellyai.account.OwnerFence();
 private final JdbcClient jdbc;
 private final TransactionTemplate tx;
 private final TransactionTemplate readTx;
 private final OwnerPolicies policies;
 private final UserEvidence evidence;
 private final SyntheticContext context;
 private final Clock clock;
 @org.springframework.beans.factory.annotation.Value("${jelly.s3.offline:false}")
 private boolean offline;
 @org.springframework.beans.factory.annotation.Autowired
 public ConversationStore(JdbcClient jdbc,PlatformTransactionManager manager,OwnerPolicies policies,UserEvidence evidence,SyntheticContext context,Clock clock,com.jellyai.account.OwnerFence fence){
  this(jdbc,manager,policies,evidence,context,clock);gate=fence;
 }
 public ConversationStore(JdbcClient jdbc,PlatformTransactionManager manager,OwnerPolicies policies,UserEvidence evidence,SyntheticContext context,Clock clock){
  this.jdbc=jdbc;this.tx=new TransactionTemplate(manager);this.readTx=new TransactionTemplate(manager);this.readTx.setReadOnly(true);this.policies=policies;this.evidence=evidence;this.context=context;this.clock=clock;
 }
 private record RetryAttempt(UUID id,UUID key,long ordinal,String status){}
 private record Input(UUID id,long sequence){}
 public Accepted retry(UUID owner,UUID turn,UUID retryId){
  return gate.withOwner(owner,()->guardedretry(owner,turn,retryId));
 }
 private Accepted guardedretry(UUID owner,UUID turn,UUID retryId){
  Objects.requireNonNull(owner);Objects.requireNonNull(turn);Objects.requireNonNull(retryId);
  return tx.execute(transaction->{
   var policy=policies.lock(owner).orElseThrow(()->new ConversationFault(503,"OWNER_STATE_INVALID"));
   UUID timeline=jdbc.sql("SELECT id FROM timeline WHERE owner=? FOR UPDATE").param(owner).query(UUID.class).optional().orElseThrow(()->new ConversationFault(503,"OWNER_STATE_INVALID"));
   jdbc.sql("SELECT id FROM turn WHERE owner=? AND timeline=? AND id=? FOR UPDATE").params(owner,timeline,turn).query(UUID.class).optional().orElseThrow(()->new ConversationFault(404,"NOT_FOUND"));
   var input=jdbc.sql("SELECT id,seq FROM message WHERE owner=? AND turn_id=? AND role='USER'").params(owner,turn).query((rs,row)->new Input(rs.getObject(1,UUID.class),rs.getLong(2))).optional().orElseThrow(()->new ConversationFault(404,"NOT_FOUND"));
   var attempts=jdbc.sql("SELECT id,retry_id,ordinal,status FROM attempt WHERE owner=? AND turn_id=? ORDER BY id FOR UPDATE").params(owner,turn).query((rs,row)->new RetryAttempt(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getLong(3),rs.getString(4))).list();
   if(attempts.isEmpty())throw new IllegalStateException("Turn requires initial attempt");
   var source=evidence.lockChatSource(owner,input.id()).orElseThrow(()->new ConversationFault(404,"NOT_FOUND"));
   if(source.state().equals("PURGED")||jdbc.sql("SELECT count(*) FROM evidence WHERE owner=? AND id=? AND NOT metadata_visible").params(owner,source.id()).query(Integer.class).single()>0)throw new ConversationFault(404,"NOT_FOUND");
   var replay=attempts.stream().filter(a->retryId.equals(a.key())).findFirst();
   if(replay.isPresent())requireReplayVisible(owner,replay.get().id());
   if(replay.isPresent())return new Accepted(receipt(turn,input.id(),replay.get().id(),replay.get().status()),false);
   if(policies.retryBlocked(owner,source.id()))throw new ConversationFault(409,"INVALID_STATE");
   if(!source.state().equals("ACTIVE"))throw new ConversationFault(409,"INVALID_STATE");
   long latestSequence=jdbc.sql("SELECT max(seq) FROM message WHERE owner=? AND timeline=? AND role='USER'").params(owner,timeline).query(Long.class).single();
   if(input.sequence()!=latestSequence)throw new ConversationFault(409,"INVALID_STATE");
   boolean busy=jdbc.sql("SELECT EXISTS(SELECT 1 FROM attempt WHERE owner=? AND timeline=? AND status IN('QUEUED','RUNNING'))").params(owner,timeline).query(Boolean.class).single();
   if(busy)throw new ConversationFault(409,"GENERATION_BUSY");
   var latest=attempts.stream().max(java.util.Comparator.comparingLong(RetryAttempt::ordinal)).orElseThrow();
   if(!java.util.Set.of("FAILED","CANCELLED").contains(latest.status()))throw new ConversationFault(409,"INVALID_STATE");
   UUID attempt=UUID.randomUUID();var now=clock.instant();
   jdbc.sql("INSERT INTO attempt(id,owner,timeline,turn_id,ordinal,retry_id,status,epoch,identity_version,identity_hash,created_at,deadline_at) VALUES (?,?,?,?,?,?,'QUEUED',?,?,?,?,?)")
    .params(attempt,owner,timeline,turn,Math.addExact(latest.ordinal(),1),retryId,policy.epoch(),SyntheticContext.VERSION,SyntheticContext.HASH,Timestamp.from(now),Timestamp.from(now.plusSeconds(120))).update();
   return admit(owner,turn,input.id(),attempt);
  });
 }
 public Accepted accept(UUID owner,UUID clientId,String text){
  return gate.withOwner(owner,()->guardedaccept(owner,clientId,text));
 }
 private Accepted guardedaccept(UUID owner,UUID clientId,String text){
  Objects.requireNonNull(owner);Objects.requireNonNull(clientId);
  return tx.execute(transaction->{
   var policy=policies.lock(owner).orElseThrow(()->new ConversationFault(503,"OWNER_STATE_INVALID"));
   UUID timeline=jdbc.sql("SELECT id FROM timeline WHERE owner=? FOR UPDATE").param(owner).query(UUID.class).optional().orElseThrow(()->new ConversationFault(503,"OWNER_STATE_INVALID"));
   var existing=jdbc.sql("""
    SELECT t.id,m.id,a.id,m.content,a.status FROM turn t
    JOIN message m ON m.owner=t.owner AND m.turn_id=t.id AND m.role='USER'
    JOIN attempt a ON a.owner=t.owner AND a.turn_id=t.id AND a.ordinal=1
    WHERE t.owner=? AND t.timeline=? AND t.client_id=? FOR UPDATE OF t,a
    """).params(owner,timeline,clientId).query((rs,row)->new Existing(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getObject(3,UUID.class),rs.getString(4),rs.getString(5))).optional();
   if(existing.isPresent()){
    var original=existing.get();
    requireReplayVisible(owner,original.attemptId());
    var source=evidence.lockChatSource(owner,original.messageId()).orElseThrow(()->new ConversationFault(404,"NOT_FOUND"));
    if(source.state().equals("PURGED")||jdbc.sql("SELECT count(*) FROM evidence WHERE owner=? AND id=? AND NOT metadata_visible").params(owner,source.id()).query(Integer.class).single()>0)throw new ConversationFault(404,"NOT_FOUND");
    if(!Objects.equals(original.text(),text))throw new ConversationFault(409,"IDEMPOTENCY_CONFLICT");
    return new Accepted(receipt(original.turnId(),original.messageId(),original.attemptId(),original.status()),false);
   }
   SyntheticContext.Envelope envelope;
   try{envelope=context.assemble(text,policy.timezone(),policy.locale());}
   catch(IllegalArgumentException invalid){throw new ConversationFault(422,"INVALID_INPUT");}
   boolean busy=jdbc.sql("SELECT EXISTS(SELECT 1 FROM attempt WHERE owner=? AND timeline=? AND status IN('QUEUED','RUNNING'))").params(owner,timeline).query(Boolean.class).single();
   if(busy)throw new ConversationFault(409,"GENERATION_BUSY");
   UUID turn=UUID.randomUUID(),message=UUID.randomUUID(),attempt=UUID.randomUUID();
   var now=clock.instant();
   long seq=jdbc.sql("UPDATE timeline SET next_seq=next_seq+1 WHERE owner=? AND id=? RETURNING next_seq-1").params(owner,timeline).query(Long.class).single();
   jdbc.sql("INSERT INTO turn(id,owner,timeline,client_id,created_at) VALUES (?,?,?,?,?)").params(turn,owner,timeline,clientId,Timestamp.from(now)).update();
   jdbc.sql("INSERT INTO message(id,owner,timeline,turn_id,seq,role,content,created_at) VALUES (?,?,?,?,?,'USER',?,?)").params(message,owner,timeline,turn,seq,text,Timestamp.from(now)).update();
   evidence.appendChat(new UserEvidence.Append(owner,message,now,policy.epoch(),policy.autoEnabled()));
   jdbc.sql("INSERT INTO attempt(id,owner,timeline,turn_id,ordinal,status,epoch,identity_version,identity_hash,created_at,deadline_at) VALUES (?,?,?,?,1,'QUEUED',?,?,?,?,?)")
    .params(attempt,owner,timeline,turn,policy.epoch(),envelope.identityVersion(),envelope.identityHash(),Timestamp.from(now),Timestamp.from(now.plusSeconds(120))).update();
   return admit(owner,turn,message,attempt);
  });
 }
 private Accepted admit(UUID owner,UUID turn,UUID message,UUID attempt){
  if(offline){
   var day=jdbc.sql("SELECT (clock_timestamp() AT TIME ZONE 'UTC')::date").query(java.time.LocalDate.class).single();
   int held=jdbc.sql("""
    INSERT INTO usage_day(owner,day_utc,reserved_units) VALUES (?,?,56000)
    ON CONFLICT(owner,day_utc) DO UPDATE
    SET reserved_units=usage_day.reserved_units+56000,version=usage_day.version+1
    WHERE usage_day.used_units+usage_day.reserved_units+56000<=140000
    """).params(owner,day).update();
   if(held==0){
    jdbc.sql("UPDATE attempt SET status='FAILED',error_code='BUDGET_EXCEEDED',finished_at=clock_timestamp() WHERE owner=? AND id=?")
     .params(owner,attempt).update();
    return new Accepted(receipt(turn,message,attempt,"FAILED"),true);
   }
   jdbc.sql("INSERT INTO offline_chat_hold(owner,attempt_id,reservation_id,day_utc) VALUES (?,?,?,?)")
    .params(owner,attempt,UUID.randomUUID(),day).update();
  }
  return new Accepted(receipt(turn,message,attempt,"QUEUED"),true);
 }
 private static Receipt receipt(UUID turn,UUID message,UUID attempt,String status){return new Receipt(turn,message,attempt,status,"/api/v1/chat/attempts/"+attempt);}
}
