package com.jellyai.conversation;

import com.jellyai.gateway.ModelGateway;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import com.jellyai.account.OwnerPolicies;
import com.jellyai.evidence.UserEvidence;
import com.jellyai.context.SyntheticContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;

@Service
public class AttemptLifecycle {
 public boolean finish(Dispatch dispatch,ModelGateway.Result result,long elapsedNanos){
  if(dispatch==null||dispatch.claim()==null||dispatch.envelope()==null||dispatch.reservationId()==null)return false;
  var claim=dispatch.claim();
  return withOwner(claim.owner(),()->{try{return tx.execute(status->{
   var locked=lock(claim.owner(),claim.attemptId());if(locked==null)return false;var row=locked.row();
   if(!Objects.equals(row.token(),claim.token())||!Objects.equals(row.reservationId(),dispatch.reservationId())||row.inputUnits()==null||row.inputUnits()!=dispatch.envelope().units())return false;
   long known=knownCharge(row,result);
   if(!row.state().equals("RUNNING")){
    if(row.state().equals("COMPLETED")){
     var committed=jdbc.sql("SELECT content FROM message WHERE owner=? AND attempt_id=? AND role='ASSISTANT'").params(row.owner(),row.id()).query(String.class).optional();
     if(result==null||result.kind()!=ModelGateway.Kind.COMPLETE||committed.isEmpty()||!Objects.equals(committed.get(),result.text()))known=-1;
    }
    if(Set.of("COMPLETED","FAILED","CANCELLED").contains(row.state()))settleOutcome(row,known,known>=0?result.usage().outputUnits():null);
    return false;
   }
   var denied=denial(locked);

   if(denied==null&&(elapsedNanos<0||dispatch.remainingNanos()<=0))denied=new Denial("FAILED","INTERNAL_ERROR");
   if(denied==null&&elapsedNanos>=dispatch.remainingNanos())denied=new Denial("FAILED","DEADLINE_EXCEEDED");
   if(denied!=null){setTerminal(row,denied.state(),denied.code());settleOutcome(row,known,known>=0?result.usage().outputUnits():null);return false;}
   if(result==null||result.kind()==null){setTerminal(row,"FAILED","INTERNAL_ERROR");settleOutcome(row,-1,null);return false;}
   if(result.kind()==ModelGateway.Kind.COMPLETE){
    if(!validText(result.text())){setTerminal(row,"FAILED","INTERNAL_ERROR");settleOutcome(row,-1,null);return false;}
    int bytes=result.text().getBytes(StandardCharsets.UTF_8).length;
    if(bytes>2000||row.inputUnits()+bytes>14000){setTerminal(row,"FAILED","BUDGET_EXCEEDED");settleOutcome(row,-1,null);return false;}
    if(result.usage()==null||result.usage().kind()==null||(result.usage().kind()==ModelGateway.UsageKind.KNOWN&&known<0)){setTerminal(row,"FAILED","INTERNAL_ERROR");settleOutcome(row,-1,null);return false;}
    long lineage=jdbc.sql("SELECT count(*) FROM attempt_evidence WHERE owner=? AND attempt_id=? AND evidence_id=? AND use_purpose='CURRENT_INPUT'").params(row.owner(),row.id(),locked.source().id()).query(Long.class).single();
    if(lineage!=1)throw new IllegalStateException("Dispatch requires admitted current-input lineage");
    var admitted=frozenByClaim.get(claim);
    if(admitted==null||!admitted.dispatch().equals(dispatch)||!validFrozen(locked)){setTerminal(row,"CANCELLED",null);settleOutcome(row,known,known>=0?result.usage().outputUnits():null);return false;}
    long sequence=jdbc.sql("UPDATE timeline SET next_seq=next_seq+1 WHERE owner=? AND id=? RETURNING next_seq-1").params(row.owner(),row.timeline()).query(Long.class).single();
    jdbc.sql("INSERT INTO message(id,owner,timeline,turn_id,attempt_id,seq,role,content,created_at) VALUES (?,?,?,?,?,?,'ASSISTANT',?,?)")
     .params(UUID.randomUUID(),row.owner(),row.timeline(),row.turn(),row.id(),sequence,result.text(),Timestamp.from(clock.instant())).update();
    setTerminal(row,"COMPLETED",null);
    jdbc.sql("UPDATE turn SET selected_attempt=? WHERE owner=? AND id=?").params(row.id(),row.owner(),row.turn()).update();
    settleOutcome(row,known,known>=0?result.usage().outputUnits():null);
    if(!terminalTemporal(dispatch,locked,clock.instant()))throw new PublicationExpired();return true;
   }
   if(result.kind()==ModelGateway.Kind.CANCELLED)setTerminal(row,"CANCELLED",null);
   else setTerminal(row,"FAILED",safeFailureCode(result.code()));
   settleOutcome(row,known,known>=0?result.usage().outputUnits():null);return false;
  });}catch(PublicationExpired expired){return abortPublication(dispatch,result);}});
 }
 private static final class PublicationExpired extends RuntimeException{}
 private boolean terminalTemporal(Dispatch dispatch,Locked locked,Instant now){
  var admitted=frozenByClaim.get(dispatch.claim());return admitted!=null&&now.isBefore(locked.row().deadline())&&now.isBefore(locked.row().leaseUntil())&&com.jellyai.context.RecallContext.temporal(admitted.frozen().units(),now);
 }
 private boolean abortPublication(Dispatch dispatch,ModelGateway.Result result){return tx.execute(status->{
  var claim=dispatch.claim();var locked=lock(claim.owner(),claim.attemptId());if(locked==null)return false;var row=locked.row();if(!current(row,claim))return false;
  var denied=denial(locked);setTerminal(row,denied==null?"CANCELLED":denied.state(),denied==null?null:denied.code());long known=knownCharge(row,result);settleOutcome(row,known,known>=0?result.usage().outputUnits():null);return false;
 });}
 public void cancel(UUID owner,UUID attempt){
  withOwner(owner,()->tx.execute(status->{
   var locked=lock(owner,attempt);if(locked==null||locked.source()==null||locked.source().state().equals("PURGED"))throw new ConversationFault(404,"NOT_FOUND");
   if(Set.of("QUEUED","RUNNING").contains(locked.row().state()))terminal(locked.row(),"CANCELLED",null);
   return null;
  }));
 }
 private static String safeFailureCode(String code){
  return code!=null&&Set.of("PROVIDER_UNAVAILABLE","INCOMPLETE_OUTPUT","DEADLINE_EXCEEDED","UNEXPECTED_TOOL_PROPOSAL","BUDGET_EXCEEDED","INTERNAL_ERROR").contains(code)?code:"INTERNAL_ERROR";
 }
 private static boolean validText(String text){
  if(text==null||text.indexOf(0)>=0)return false;
  for(int i=0;i<text.length();i++){
   char ch=text.charAt(i);if(Character.isLowSurrogate(ch))return false;
   if(Character.isHighSurrogate(ch)){if(++i>=text.length()||!Character.isLowSurrogate(text.charAt(i)))return false;}
  }return true;
 }
 private static long knownCharge(Row row,ModelGateway.Result result){
  if(result==null||result.kind()==null||result.usage()==null||result.usage().kind()!=ModelGateway.UsageKind.KNOWN)return -1;
  var usage=result.usage();if(usage.inputUnits()==null||usage.outputUnits()==null||row.inputUnits()==null||!row.inputUnits().equals(usage.inputUnits()))return -1;
  if(usage.inputUnits()<0||usage.inputUnits()>12000||usage.outputUnits()<0||usage.outputUnits()>2000||usage.inputUnits()+usage.outputUnits()>14000)return -1;
  if(result.kind()==ModelGateway.Kind.COMPLETE&&(!validText(result.text())||result.text().getBytes(StandardCharsets.UTF_8).length!=usage.outputUnits()))return -1;
  return (long)usage.inputUnits()+usage.outputUnits();
 }
 private void settleOutcome(Row row,long known,Integer output){
  boolean reserved=row.reservationState().equals("RESERVED"),correction=row.reservationState().equals("SETTLED_CONSERVATIVE")&&known>=0;
  if(!reserved&&!correction)return;
  long charge=known>=0?known:row.dispatched()?14000:0;
  long reserveDelta=reserved?-14000:0,usedDelta=charge-(reserved?0:row.chargedUnits());
  int changed=jdbc.sql("UPDATE usage_day SET reserved_units=reserved_units+?,used_units=used_units+?,version=version+1 WHERE owner=? AND day_utc=? AND reserved_units+?>=0 AND used_units+?>=0")
   .params(reserveDelta,usedDelta,row.owner(),row.reservationDay(),reserveDelta,usedDelta).update();
  if(changed!=1)throw new IllegalStateException("Invalid quota reconciliation");
  String state=known>=0?"SETTLED_KNOWN":row.dispatched()?"SETTLED_CONSERVATIVE":"RELEASED";
  changed=jdbc.sql("UPDATE attempt SET reservation_state=?,charged_units=?,usage_output=?,reconciliation_version=reconciliation_version+1 WHERE owner=? AND id=? AND reservation_id=? AND reservation_state=? AND reconciliation_version=?")
   .params(state,charge,output,row.owner(),row.id(),row.reservationId(),row.reservationState(),row.reconciliationVersion()).update();
  if(changed!=1)throw new IllegalStateException("Reconciliation changed while locked");
 }
 public int recover(){
  var candidates=jdbc.sql("SELECT id,owner FROM attempt WHERE status IN('QUEUED','RUNNING') ORDER BY owner,id")
   .query((rs,row)->new UUID[]{rs.getObject(1,UUID.class),rs.getObject(2,UUID.class)}).list();
  int changed=0;
  for(var candidate:candidates){
   boolean terminalized=withOwner(candidate[1],()->tx.execute(status->{
    var locked=lock(candidate[1],candidate[0]);if(locked==null)return false;
    var row=locked.row();if(!Set.of("QUEUED","RUNNING").contains(row.state()))return false;
    if(row.state().equals("RUNNING")){
     var denied=denial(locked);if(denied==null)return false;
     terminal(row,denied.state(),denied.code());return true;
    }
    if(!clock.instant().isBefore(row.deadline())){terminal(row,"FAILED","DEADLINE_EXCEEDED");return true;}
    if(!eligible(locked)){terminal(row,"CANCELLED",null);return true;}
    return false;
   }));
   if(terminalized)changed++;
  }return changed;
 }
 public Optional<UUID> nextQueued(){
  return jdbc.sql("SELECT id FROM attempt WHERE status='QUEUED' AND deadline_at>? ORDER BY created_at,id LIMIT 1")
   .param(Timestamp.from(clock.instant())).query(UUID.class).optional();
 }
 /** Caller may invoke only after certifying that executor handoff never occurred. */
 public void rejectDispatch(Dispatch dispatch){
  if(dispatch==null)return;var claim=dispatch.claim();
  withOwner(claim.owner(),()->tx.execute(status->{
   var locked=lock(claim.owner(),claim.attemptId());if(locked==null)return null;var row=locked.row();
   if(!current(row,claim)||!Objects.equals(row.reservationId(),dispatch.reservationId())||!row.reservationState().equals("RESERVED"))return null;
   jdbc.sql("UPDATE attempt SET dispatch_permitted=false WHERE owner=? AND id=? AND lease_token=? AND reservation_state='RESERVED'")
    .params(row.owner(),row.id(),claim.token()).update();
   row=find(row.id(),row.owner(),false).orElseThrow();
   terminal(row,"FAILED","INTERNAL_ERROR");return null;
  }));
 }
 public record Claim(UUID owner,UUID attemptId,UUID token){}
 public record Dispatch(Claim claim,SyntheticContext.Envelope envelope,Instant deadline,long remainingNanos,UUID reservationId){}
 // A live worker can certify non-dispatch only until it initiates this exact permit.
 // This proof intentionally does not survive a crash or transfer to another process.
 private final Map<Claim,UUID> waitingForStart=new ConcurrentHashMap<>();
 public Optional<Dispatch> prepareWorker(Claim claim){
  return withOwner(claim.owner(),()->{
   var admitted=admit(claim);
   admitted.ifPresent(work->waitingForStart.put(claim,work.reservationId()));
   return admitted;
  });
 }
 public void forgetPending(Dispatch work){
  waitingForStart.remove(work.claim(),work.reservationId());
  frozenByClaim.remove(work.claim());
 }
 private record Admission(Dispatch dispatch,RecallBindings.Frozen frozen){}
 private final Map<Claim,Admission> frozenByClaim=new ConcurrentHashMap<>();
 public Optional<Dispatch> admit(Claim claim){
  return withOwner(claim.owner(),()->{
   Optional<Admission> admitted=tx.execute(status->{
    var locked=lock(claim.owner(),claim.attemptId(),claim);if(locked==null||!current(locked.row(),claim))return Optional.empty();
    if(!guard(locked))return Optional.empty();var row=locked.row();
    if(row.dispatched()||row.reservationId()!=null||locked.reserveDay()==null)return Optional.empty();
    com.jellyai.context.RecallPacking.Packed packed;
    try{
     var mandatory=context.assemble(row.text(),locked.policy().timezone(),locked.policy().locale());
     long ordinal=jdbc.sql("SELECT ordinal FROM attempt WHERE owner=? AND id=?").params(row.owner(),row.id()).query(Long.class).single();
     packed=ordinal==1?new com.jellyai.context.RecallContext(jdbc,policies,clock).augment(row.owner(),locked.source().id(),row.text(),mandatory):new com.jellyai.context.RecallPacking.Packed(mandatory,List.of());
    }catch(IllegalArgumentException overflow){terminal(row,"FAILED","BUDGET_EXCEEDED");return Optional.empty();}
    var envelope=packed.envelope();
    if(!envelope.identityVersion().equals(row.identityVersion())||!envelope.identityHash().equals(row.identityHash())){terminal(row,"FAILED","INTERNAL_ERROR");return Optional.empty();}
    if(!guard(locked))return Optional.empty();
    if(jdbc.sql("UPDATE usage_day SET reserved_units=reserved_units+14000,version=version+1 WHERE owner=? AND day_utc=? AND used_units+reserved_units+14000<=140000").params(row.owner(),locked.reserveDay()).update()!=1){terminal(row,"FAILED","BUDGET_EXCEEDED");return Optional.empty();}
    UUID reservation=UUID.randomUUID();
    jdbc.sql("INSERT INTO attempt_evidence(owner,attempt_id,evidence_id,use_purpose) VALUES (?,?,?,'CURRENT_INPUT') ON CONFLICT DO NOTHING").params(row.owner(),row.id(),locked.source().id()).update();
    if(jdbc.sql("UPDATE attempt SET reservation_id=?,reservation_day=?,reserved_units=14000,reservation_state='RESERVED',dispatch_permitted=true,usage_input=? WHERE owner=? AND id=? AND lease_token=? AND status='RUNNING' AND dispatch_permitted=false AND reservation_id IS NULL").params(reservation,locked.reserveDay(),envelope.units(),row.owner(),row.id(),claim.token()).update()!=1)throw new IllegalStateException("Admission changed while locked");
    var frozen=new RecallBindings(jdbc).bind(row.owner(),row.id(),reservation,claim.token(),row.epoch(),locked.source().id(),packed);
    return Optional.of(new Admission(new Dispatch(claim,envelope,row.deadline(),Duration.between(clock.instant(),row.deadline()).toNanos(),reservation),frozen));
   });
   admitted.ifPresent(a->frozenByClaim.put(claim,a));return admitted.map(Admission::dispatch);
  });
 }
 private record Row(UUID id,UUID owner,UUID timeline,UUID turn,UUID message,String text,String state,long epoch,Instant deadline,UUID token,Instant leaseUntil,String identityVersion,String identityHash,UUID reservationId,LocalDate reservationDay,String reservationState,long chargedUnits,Integer inputUnits,Integer outputUnits,boolean dispatched,long reconciliationVersion){}
 private record Locked(Row row,OwnerPolicies.Policy policy,UserEvidence.Source source,LocalDate reserveDay){}
 private final JdbcClient jdbc;
 private final TransactionTemplate tx;
 private final OwnerPolicies policies;
 private final UserEvidence evidence;
 private final SyntheticContext context;
 private final Clock clock;
 private final com.jellyai.account.OwnerFence fence;
 @org.springframework.beans.factory.annotation.Autowired
 public AttemptLifecycle(JdbcClient jdbc,PlatformTransactionManager manager,OwnerPolicies policies,UserEvidence evidence,SyntheticContext context,Clock clock,com.jellyai.account.OwnerFence fence){
  this.jdbc=jdbc;this.tx=new TransactionTemplate(manager);this.policies=policies;this.evidence=evidence;this.context=context;this.clock=clock;this.fence=fence;
 }
 <T> T withOwner(UUID owner,Supplier<T> action){return fence.withOwner(owner,action);}
 public AttemptLifecycle(JdbcClient jdbc,PlatformTransactionManager manager,OwnerPolicies policies,UserEvidence evidence,SyntheticContext context,Clock clock){this(jdbc,manager,policies,evidence,context,clock,new com.jellyai.account.OwnerFence());}
 public Optional<Claim> claim(UUID attempt){
  var metadata=find(attempt,null,false);if(metadata.isEmpty())return Optional.empty();
  return withOwner(metadata.get().owner(),()->tx.execute(status->{
   var locked=lock(metadata.get().owner(),attempt);if(locked==null||!locked.row().state().equals("QUEUED"))return Optional.empty();
   var row=locked.row();
   if(!clock.instant().isBefore(row.deadline())){terminal(row,"FAILED","DEADLINE_EXCEEDED");return Optional.empty();}
   if(!eligible(locked)){terminal(row,"CANCELLED",null);return Optional.empty();}
   UUID token=UUID.randomUUID();
   jdbc.sql("UPDATE attempt SET status='RUNNING',lease_token=?,lease_until=? WHERE owner=? AND id=? AND status='QUEUED'")
    .params(token,Timestamp.from(clock.instant().plusSeconds(30)),row.owner(),row.id()).update();
   return Optional.of(new Claim(row.owner(),row.id(),token));
  }));
 }
 // The outer reentrant fence survives renew's transaction commit. Thread start is
 // the irrevocable handoff. Only the caller may wait for its result, after unlock.
 public boolean initiate(Dispatch dispatch,java.util.concurrent.FutureTask<?> invocation){
  var claim=dispatch.claim();return withOwner(claim.owner(),()->{
   var admitted=frozenByClaim.get(claim);if(admitted==null||!Objects.equals(waitingForStart.get(claim),admitted.dispatch().reservationId()))return false;
   if(!admitted.dispatch().equals(dispatch)){rejectDispatch(admitted.dispatch());return false;}
   if(!renew(claim))return false;
   var permit=jdbc.sql("SELECT deadline_at,lease_until FROM attempt WHERE owner=? AND id=? AND lease_token=? AND reservation_id=? AND status='RUNNING'").params(claim.owner(),claim.attemptId(),claim.token(),dispatch.reservationId()).query((r,n)->new Permit(r.getTimestamp(1).toInstant(),r.getTimestamp(2).toInstant(),true)).optional().orElse(null);if(permit==null)return false;
   // No SQL follows this fresh temporal decision before irrevocable thread start.
   if(!freshPermit(claim,permit)){endExpiredPermit(claim);return false;}
   if(!waitingForStart.remove(claim,dispatch.reservationId()))return false;
   Thread.startVirtualThread(invocation);return true;
  });
 }
 private record Permit(Instant deadline,Instant lease,boolean bound){}
 public boolean renew(Claim claim){return withOwner(claim.owner(),()->{
  var permit=renewPermit(claim);if(permit==null)return false;if(freshPermit(claim,permit))return true;endExpiredPermit(claim);return false;
 });}
 private Permit renewPermit(Claim claim){return tx.execute(status->{
  var locked=lock(claim.owner(),claim.attemptId());if(locked==null||!current(locked.row(),claim)||!guard(locked))return null;
  if(locked.row().reservationId()!=null&&!validFrozen(locked)){terminal(locked.row(),"CANCELLED",null);return null;}
  // Frozen lineage checks can outlast the prior lease. Validate at the renewal instant.
  Instant renewal=clock.instant();
  if(!guard(locked,renewal))return null;
  Instant lease=renewal.plusSeconds(30).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
  jdbc.sql("UPDATE attempt SET lease_until=? WHERE owner=? AND id=? AND lease_token=? AND status='RUNNING'").params(Timestamp.from(lease),claim.owner(),claim.attemptId(),claim.token()).update();
  var permit=new Permit(locked.row().deadline(),lease,locked.row().reservationId()!=null);
  if(!freshPermit(claim,permit)){terminal(locked.row(),"CANCELLED",null);return null;}return permit;
 });}
 private boolean freshPermit(Claim claim,Permit permit){
  Instant now=clock.instant();if(!now.isBefore(permit.deadline())||!now.isBefore(permit.lease()))return false;
  var admitted=frozenByClaim.get(claim);return !permit.bound()||(admitted!=null&&com.jellyai.context.RecallContext.temporal(admitted.frozen().units(),now));
 }
 private void endExpiredPermit(Claim claim){tx.executeWithoutResult(status->{
  var locked=lock(claim.owner(),claim.attemptId());if(locked==null||!current(locked.row(),claim))return;var denied=denial(locked);terminal(locked.row(),denied==null?"CANCELLED":denied.state(),denied==null?null:denied.code());
 });}
 private boolean validFrozen(Locked locked){
  var row=locked.row();var admitted=frozenByClaim.get(new Claim(row.owner(),row.id(),row.token()));if(admitted==null)return false;var frozen=admitted.frozen();
  return row.epoch()==frozen.epoch()&&Objects.equals(row.reservationId(),frozen.reservation())&&row.deadline().equals(admitted.dispatch().deadline())&&new RecallBindings(jdbc).valid(frozen)&&new com.jellyai.context.RecallContext(jdbc,policies,clock).valid(row.owner(),frozen.units(),clock.instant());
 }
 private boolean current(Row row,Claim claim){return row.state().equals("RUNNING")&&Objects.equals(row.token(),claim.token())&&row.owner().equals(claim.owner());}
 private boolean eligible(Locked locked){return locked.row().epoch()==locked.policy().epoch()&&locked.source()!=null&&locked.source().state().equals("ACTIVE");}
 private record Denial(String state,String code){}
 private Denial denial(Locked locked){return denial(locked,clock.instant());}
 private Denial denial(Locked locked,Instant now){
  var row=locked.row();
  if(!now.isBefore(row.deadline()))return new Denial("FAILED","DEADLINE_EXCEEDED");
  if(row.leaseUntil()==null||!now.isBefore(row.leaseUntil()))return new Denial("FAILED","LEASE_EXPIRED");
  if(!eligible(locked))return new Denial("CANCELLED",null);return null;
 }
 private boolean guard(Locked locked){return guard(locked,clock.instant());}
 private boolean guard(Locked locked,Instant now){
  var denied=denial(locked,now);if(denied==null)return true;terminal(locked.row(),denied.state(),denied.code());return false;
 }
 private void setTerminal(Row row,String state,String code){
  int changed=jdbc.sql("UPDATE attempt SET status=?,error_code=?,finished_at=? WHERE owner=? AND id=? AND status IN('QUEUED','RUNNING')")
   .params(state,code,Timestamp.from(clock.instant()),row.owner(),row.id()).update();
  if(changed!=1)throw new IllegalStateException("Terminal changed while locked");
 }
 private void terminal(Row row,String state,String code){setTerminal(row,state,code);if(row.reservationState().equals("RESERVED"))settleUnknown(row);}
 private void settleUnknown(Row row){
  if(row.dispatched() && row.reservationId()!=null &&
     row.reservationId().equals(waitingForStart.get(new Claim(row.owner(),row.id(),row.token())))){
   int changed=jdbc.sql("UPDATE attempt SET dispatch_permitted=false WHERE owner=? AND id=? AND lease_token=? AND reservation_id=? AND reservation_state='RESERVED'")
      .params(row.owner(),row.id(),row.token(),row.reservationId()).update();
   if(changed!=1)throw new IllegalStateException("Reservation changed during cancellation");
   row=find(row.id(),row.owner(),false).orElseThrow();
  }
  settleOutcome(row,-1,null);
 }
 private Locked lock(UUID owner,UUID attempt){return lock(owner,attempt,null);}
 private Locked lock(UUID owner,UUID attempt,Claim admission){
  var metadata=find(attempt,owner,false);if(metadata.isEmpty())return null;
  var policy=policies.lock(owner).orElseThrow(()->new ConversationFault(503,"OWNER_STATE_INVALID"));
  // Re-read mutable reservation metadata under the owner lock before ordered day locks.
  var row=find(attempt,owner,false).orElseThrow();
  var days=new TreeSet<LocalDate>();if(row.reservationDay()!=null)days.add(row.reservationDay());LocalDate reserveDay=null;
  var now=clock.instant();
  if(admission!=null&&current(row,admission)&&!row.dispatched()&&row.reservationId()==null&&row.epoch()==policy.epoch()&&now.isBefore(row.deadline())&&row.leaseUntil()!=null&&now.isBefore(row.leaseUntil())){
   var source=evidence.chatSource(owner,row.message());
   if(source.isPresent()&&source.get().state().equals("ACTIVE")){
    reserveDay=now.atZone(ZoneOffset.UTC).toLocalDate();days.add(reserveDay);
    jdbc.sql("INSERT INTO usage_day(owner,day_utc) VALUES (?,?) ON CONFLICT DO NOTHING").params(owner,reserveDay).update();
   }
  }
  for(var day:days)jdbc.sql("SELECT day_utc FROM usage_day WHERE owner=? AND day_utc=? FOR UPDATE").params(owner,day).query(LocalDate.class).single();
  jdbc.sql("SELECT id FROM timeline WHERE owner=? AND id=? FOR UPDATE").params(owner,row.timeline()).query(UUID.class).optional().orElseThrow(()->new ConversationFault(503,"OWNER_STATE_INVALID"));
  jdbc.sql("SELECT id FROM turn WHERE owner=? AND id=? FOR UPDATE").params(owner,row.turn()).query(UUID.class).single();
  row=find(attempt,owner,true).orElseThrow();
  var source=evidence.lockChatSource(owner,row.message()).orElse(null);
  return new Locked(row,policy,source,reserveDay);
 }
 private Optional<Row> find(UUID attempt,UUID owner,boolean lock){
  String sql="SELECT a.*,m.id AS input_id,m.content AS input_text FROM attempt a JOIN message m ON m.owner=a.owner AND m.turn_id=a.turn_id AND m.role='USER' WHERE a.id=?"+(owner==null?"":" AND a.owner=?")+(lock?" FOR UPDATE OF a":"");
  var statement=jdbc.sql(sql).param(attempt);if(owner!=null)statement.param(owner);return statement.query(AttemptLifecycle::row).optional();
 }
 private static Row row(ResultSet rs,int index)throws SQLException{
  var lease=rs.getTimestamp("lease_until");var input=(Number)rs.getObject("usage_input");var output=(Number)rs.getObject("usage_output");
  return new Row(rs.getObject("id",UUID.class),rs.getObject("owner",UUID.class),rs.getObject("timeline",UUID.class),rs.getObject("turn_id",UUID.class),rs.getObject("input_id",UUID.class),rs.getString("input_text"),rs.getString("status"),rs.getLong("epoch"),rs.getTimestamp("deadline_at").toInstant(),rs.getObject("lease_token",UUID.class),lease==null?null:lease.toInstant(),rs.getString("identity_version"),rs.getString("identity_hash"),rs.getObject("reservation_id",UUID.class),rs.getObject("reservation_day",LocalDate.class),rs.getString("reservation_state"),rs.getLong("charged_units"),input==null?null:input.intValue(),output==null?null:output.intValue(),rs.getBoolean("dispatch_permitted"),rs.getLong("reconciliation_version"));
 }
}
