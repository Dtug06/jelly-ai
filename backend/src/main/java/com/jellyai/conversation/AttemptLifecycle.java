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
 public boolean finishContinuation(Dispatch dispatch,CallProof proof,ModelGateway.Result result,long elapsedNanos){
  if(proof==null||dispatch==null||proof.ordinal()<2||proof.ordinal()>4
     ||!Objects.equals(dispatch.claim(),proof.claim())||!Objects.equals(dispatch.reservationId(),proof.reservation())
     ||proof.input()<1||proof.input()>12000)return false;
  return finishBound(dispatch,proof,result,elapsedNanos);
 }
 private boolean observeContinuation(CallProof proof,ModelGateway.Result result){
  var usage=result==null?null:result.usage();
  Integer bytes=result!=null&&result.kind()==ModelGateway.Kind.COMPLETE&&validText(result.text())
      ?result.text().getBytes(StandardCharsets.UTF_8).length:null;
  boolean valid=usage!=null&&proof.output()>=0&&proof.output()<=2000
    &&Objects.equals(usage.proofId(),proof.id())
    &&(proof.id()==null
       ?usage.kind()==ModelGateway.UsageKind.UNKNOWN&&Objects.equals(bytes,proof.output())
       :knownCharge(proof.input(),result)==proof.input()+proof.output());
  // A terminal transition may already have won. Keep the observation for accounting
  // without admitting another call or changing the terminal conversation state.
  int matched=jdbc.sql("""
   UPDATE offline_call SET observed_output=coalesce(observed_output,cast(? AS integer)),
    review_required=review_required OR ? OR (observed_output IS NOT NULL
     AND observed_output<>coalesce(cast(? AS integer),observed_output))
   WHERE reservation_id=? AND ordinal=? AND lease_token=? AND epoch=? AND request_digest=?
    AND input_bytes=? AND crossing_at IS NOT NULL AND proof_id IS NULL
   """).params(bytes,!valid,bytes,proof.reservation(),proof.ordinal(),proof.claim().token(),
     proof.epoch(),proof.digest(),proof.input()).update();
  return valid&&matched==1;
 }
 public boolean finish(Dispatch dispatch,ModelGateway.Result result,long elapsedNanos){
  return finishBound(dispatch,null,result,elapsedNanos);
 }
 private boolean finishBound(Dispatch dispatch,CallProof proof,ModelGateway.Result result,long elapsedNanos){
  if(dispatch==null||dispatch.claim()==null||dispatch.envelope()==null||dispatch.reservationId()==null)return false;
  var claim=dispatch.claim();
  return withOwner(claim.owner(),()->{try{return tx.execute(status->{
   var locked=lock(claim.owner(),claim.attemptId());if(locked==null)return false;var row=locked.row();
   if(!Objects.equals(row.token(),claim.token())||!Objects.equals(row.reservationId(),dispatch.reservationId())||row.inputUnits()==null||row.inputUnits()!=dispatch.envelope().units())return false;
   // Legacy settlement columns mirror the first call only.
   long known=proof==null?knownCharge(row.inputUnits(),result):-1;
   if(proof!=null){
    if(row.epoch()!=proof.epoch()||!observeContinuation(proof,result)
       ||!current(row,claim)||!recordFinalProof(proof,result))return false;
   }else if(offlineHold(row).isPresent()&&!acceptFirstEvidence(row,dispatch,result,known)){
    var active=frozenByClaim.get(claim);
    if(current(row,claim)&&active!=null&&dispatch.equals(active.dispatch())&&jdbc.sql("""
       SELECT EXISTS(SELECT 1 FROM offline_call WHERE reservation_id=? AND ordinal=1
        AND crossing_at IS NOT NULL AND proof_id IS NULL)
       """).param(row.reservationId()).query(Boolean.class).single()){
     boolean oversized=result!=null&&result.text()!=null&&result.text().getBytes(StandardCharsets.UTF_8).length>2000;
     terminal(row,"FAILED",oversized?"BUDGET_EXCEEDED":"INTERNAL_ERROR");
    }
    return false;
   }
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
    if(result.usage()==null||result.usage().kind()==null||(proof==null&&result.usage().kind()==ModelGateway.UsageKind.KNOWN&&known<0)){setTerminal(row,"FAILED","INTERNAL_ERROR");settleOutcome(row,-1,null);return false;}
    long lineage=jdbc.sql("SELECT count(*) FROM attempt_evidence WHERE owner=? AND attempt_id=? AND evidence_id=? AND use_purpose='CURRENT_INPUT'").params(row.owner(),row.id(),locked.source().id()).query(Long.class).single();
    if(lineage!=1)throw new IllegalStateException("Dispatch requires admitted current-input lineage");
    var admitted=frozenByClaim.get(claim);
    if(admitted==null||!admitted.dispatch().equals(dispatch)||!validFrozen(locked)){setTerminal(row,"CANCELLED",null);settleOutcome(row,known,known>=0?result.usage().outputUnits():null);return false;}
    var publication=new PublishedSources.Answer(result.text(),null);
    if(admitted.offline()){
     var registry=new java.util.HashMap<String,SyntheticTools.Source>();
     sources.getOrDefault(claim,Map.of()).forEach((id,binding)->registry.put(id,binding.source()));
     publication=PublishedSources.resolve(row.text(),result.text(),registry);
     if(publication==null){
      setTerminal(row,"FAILED","INCOMPLETE_OUTPUT");settleOutcome(row,known,known>=0?result.usage().outputUnits():null);return false;
     }
     PublishedSources.save(jdbc,row.owner(),row.id(),publication.source());
    }
    long sequence=jdbc.sql("UPDATE timeline SET next_seq=next_seq+1 WHERE owner=? AND id=? RETURNING next_seq-1").params(row.owner(),row.timeline()).query(Long.class).single();
    jdbc.sql("INSERT INTO message(id,owner,timeline,turn_id,attempt_id,seq,role,content,created_at) VALUES (?,?,?,?,?,?,'ASSISTANT',?,?)")
     .params(UUID.randomUUID(),row.owner(),row.timeline(),row.turn(),row.id(),sequence,publication.text(),Timestamp.from(clock.instant())).update();
    setTerminal(row,"COMPLETED",null);
    jdbc.sql("UPDATE turn SET selected_attempt=? WHERE owner=? AND id=?").params(row.id(),row.owner(),row.turn()).update();
    settleOutcome(row,known,known>=0?result.usage().outputUnits():null);
    if(!terminalTemporal(dispatch,locked,clock.instant()))throw new PublicationExpired();return true;
   }
   if(result.kind()==ModelGateway.Kind.CANCELLED)setTerminal(row,"CANCELLED",null);
   else setTerminal(row,"FAILED",safeFailureCode(result.code()));
   settleOutcome(row,known,known>=0?result.usage().outputUnits():null);return false;
  });}catch(PublicationExpired expired){return abortPublication(dispatch,result,proof);}});
 }
 private boolean recordFinalProof(CallProof proof,ModelGateway.Result result){
  boolean matches=Objects.equals(proof.id(),result.usage().proofId());
  if(matches&&proof.id()!=null)lockProof(proof.id());
  boolean accepted=matches&&jdbc.sql("""
   UPDATE offline_call c SET proof_id=?,output_bytes=?,observed_output=?
   WHERE reservation_id=? AND ordinal=? AND lease_token=? AND epoch=? AND request_digest=?
    AND input_bytes=? AND crossing_at IS NOT NULL AND proof_id IS NULL
    AND (observed_output IS NULL OR observed_output=?)
    AND NOT EXISTS(SELECT 1 FROM offline_call WHERE proof_id=?)
    AND NOT EXISTS(SELECT 1 FROM offline_call n WHERE n.reservation_id=c.reservation_id AND n.ordinal>c.ordinal)
   """).params(proof.id(),proof.id()==null?null:proof.output(),proof.output(),proof.reservation(),proof.ordinal(),proof.claim().token(),
     proof.epoch(),proof.digest(),proof.input(),proof.output(),proof.id()).update()==1;
  if(!accepted)jdbc.sql("""
   UPDATE offline_call SET review_required=true,observed_output=coalesce(observed_output,?)
   WHERE reservation_id=? AND ordinal=? AND lease_token=? AND epoch=? AND request_digest=?
     AND input_bytes=? AND crossing_at IS NOT NULL AND proof_id IS NULL
   """).params(proof.output(),proof.reservation(),proof.ordinal(),proof.claim().token(),proof.epoch(),
     proof.digest(),proof.input()).update();
  return accepted;
 }
 private void lockProof(UUID id){
  jdbc.sql("SELECT pg_advisory_xact_lock(?)").param(id.getMostSignificantBits()).query((rs,i)->true).single();
 }
 private static final class PublicationExpired extends RuntimeException{}
 private boolean terminalTemporal(Dispatch dispatch,Locked locked,Instant now){
  if(!sourcesFresh(dispatch.claim(),now))return false;
  var admitted=frozenByClaim.get(dispatch.claim());return admitted!=null&&now.isBefore(locked.row().deadline())&&now.isBefore(locked.row().leaseUntil())&&com.jellyai.context.RecallContext.temporal(admitted.frozen().units(),now);
 }
 private boolean abortPublication(Dispatch dispatch,ModelGateway.Result result,CallProof proof){return tx.execute(status->{
  var claim=dispatch.claim();var locked=lock(claim.owner(),claim.attemptId());if(locked==null)return false;var row=locked.row();if(!current(row,claim))return false;
  if(proof!=null)recordFinalProof(proof,result);
  else if(offlineHold(row).isPresent())acceptFirstEvidence(row,dispatch,result,knownCharge(row.inputUnits(),result));
  var denied=denial(locked);setTerminal(row,denied==null?"CANCELLED":denied.state(),denied==null?null:denied.code());long known=proof==null?knownCharge(row.inputUnits(),result):-1;settleOutcome(row,known,known>=0?result.usage().outputUnits():null);return false;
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
 private static long knownCharge(Integer input,ModelGateway.Result result){
  if(result==null||result.kind()==null||result.usage()==null||result.usage().kind()!=ModelGateway.UsageKind.KNOWN)return -1;
  var usage=result.usage();if(usage.inputUnits()==null||usage.outputUnits()==null||input==null||!input.equals(usage.inputUnits()))return -1;
  if(usage.inputUnits()<0||usage.inputUnits()>12000||usage.outputUnits()<0||usage.outputUnits()>2000||usage.inputUnits()+usage.outputUnits()>14000)return -1;
  if(result.kind()==ModelGateway.Kind.COMPLETE&&(!validText(result.text())||result.text().getBytes(StandardCharsets.UTF_8).length!=usage.outputUnits()))return -1;
  return (long)usage.inputUnits()+usage.outputUnits();
 }
 private record Hold(UUID id,LocalDate day){}
 boolean offline(Dispatch work){
  var admitted=frozenByClaim.get(work.claim());
  return admitted!=null&&admitted.offline()&&admitted.dispatch().equals(work);
 }
 long offlineEpoch(Dispatch work){return frozenByClaim.get(work.claim()).frozen().epoch();}
 private <T>T offlineStep(Dispatch work,java.util.function.Function<Locked,T> action){
  var claim=work.claim();
  return withOwner(claim.owner(),()->tx.execute(status->{
   var locked=lock(claim.owner(),claim.attemptId());
   if(locked==null||!current(locked.row(),claim)||!offline(work)||!guard(locked))return null;
   if(!validFrozen(locked)){terminal(locked.row(),"CANCELLED",null);return null;}
   if(!guard(locked)||!"RESERVED".equals(locked.row().reservationState()))return null;
   return action.apply(locked);
  }));
 }
 void failOffline(Dispatch work,String code){
  offlineStep(work,locked->{terminal(locked.row(),"FAILED",safeFailureCode(code));return null;});
 }
 void rejectObserved(Dispatch work,CallProof proof,String code){
  var claim=work.claim();
  withOwner(claim.owner(),()->tx.execute(status->{
   var locked=lock(claim.owner(),claim.attemptId());
   if(locked==null||!offline(work)||!Objects.equals(locked.row().token(),claim.token()))return null;
   int matched=jdbc.sql("""
    UPDATE offline_call SET observed_output=coalesce(observed_output,?),review_required=true
    WHERE reservation_id=? AND ordinal=? AND lease_token=? AND epoch=? AND request_digest=?
     AND input_bytes=? AND crossing_at IS NOT NULL AND proof_id IS NULL
    """).params(proof.output(),work.reservationId(),proof.ordinal(),claim.token(),proof.epoch(),
      proof.digest(),proof.input()).update();
   if(matched==1&&current(locked.row(),claim))terminal(locked.row(),"FAILED",safeFailureCode(code));
   return null;
  }));
 }
 boolean recordProposal(Dispatch work,CallProof proof,ModelGateway.Result result){
  var claim=work.claim();
  Boolean accepted=withOwner(claim.owner(),()->tx.execute(status->{
   var locked=lock(claim.owner(),claim.attemptId());
   if(locked==null||!offline(work)||!Objects.equals(locked.row().token(),claim.token()))return false;
   if(!current(locked.row(),claim))return null;
   if(!recordFinalProof(proof,result)){
    terminal(locked.row(),"FAILED","INTERNAL_ERROR");
    return false;
   }
   if(!guard(locked))return false;
   if(!validFrozen(locked)){terminal(locked.row(),"CANCELLED",null);return false;}
   return guard(locked);
  }));
  if(accepted==null){
   // The response arrived after terminal settlement. Reconcile only its own slot.
   if(proof.ordinal()==1)finish(work,result,0);
   else reconcileContinuation(proof);
  }
  return Boolean.TRUE.equals(accepted);
 }
 Instant toolNow(){return clock.instant();}
 private record ToolPermit(Instant until,long started,long budget){
  long remaining(){return budget-(System.nanoTime()-started);}
 }
 private static String toolDigest(String name,Map<String,Object> fields){
  var projection=new TreeMap<>(fields);
  if(name.equals("web_fetch"))projection.put("method","GET");
  return com.jellyai.context.RecallCatalog.digest(name+":"+new tools.jackson.databind.json.JsonMapper().writeValueAsString(projection));
 }
 private <T>T invokeTool(Dispatch work,CallProof proof,int position,String id,String name,String digest,Supplier<T> source){
  if(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())
   throw new IllegalStateException("Tool handoff requires independent commit");
  var task=new java.util.concurrent.FutureTask<T>(source::get);
  ToolPermit permit=withOwner(work.claim().owner(),()->{
   var checked=offlineStep(work,locked->{
    var row=locked.row();
    var frozen=frozenByClaim.get(work.claim()).frozen();
    if(!work.claim().equals(proof.claim())||!work.reservationId().equals(proof.reservation())
       ||proof.epoch()!=row.epoch()||proof.ordinal()<1||proof.ordinal()>3)return null;
    int inserted=jdbc.sql("""
     INSERT INTO offline_tool_intent(reservation_id,ordinal,position,call_id,tool_name,request_digest,
       lineage_digest,epoch,lease_token,intent_at)
     SELECT c.reservation_id,c.ordinal,?,?,?,?,?,c.epoch,c.lease_token,?
     FROM offline_call c WHERE c.reservation_id=? AND c.ordinal=? AND c.lease_token=? AND c.epoch=?
       AND c.request_digest=? AND c.crossing_at IS NOT NULL
       AND NOT EXISTS(SELECT 1 FROM offline_call n WHERE n.reservation_id=c.reservation_id AND n.ordinal>c.ordinal)
       AND (SELECT count(*) FROM offline_tool_result r WHERE r.reservation_id=c.reservation_id)=?
     ON CONFLICT DO NOTHING
     """).params(position,id,name,digest,frozen.lineageDigest(),Timestamp.from(clock.instant()),
       work.reservationId(),proof.ordinal(),work.claim().token(),row.epoch(),proof.digest(),position-1).update();
    if(inserted!=1)return null;
    return new Permit(row.deadline(),row.leaseUntil(),true);
   });
   if(checked==null)return null;
   if(!freshPermit(work.claim(),checked)){endExpiredPermit(work.claim());return null;}
   var now=clock.instant();
   var limit=now.plusSeconds(10);
   if(work.deadline().isBefore(limit))limit=work.deadline();
   if(!now.isBefore(limit)){endExpiredPermit(work.claim());return null;}
   var bound=new ToolPermit(limit,System.nanoTime(),Duration.between(now,limit).toNanos());
   Thread.startVirtualThread(task);
   return bound;
  });
  if(permit==null)return null;
  try{
   var result=task.get(permit.remaining(),java.util.concurrent.TimeUnit.NANOSECONDS);
   if(permit.remaining()>0&&clock.instant().isBefore(permit.until()))return result;
  }catch(java.util.concurrent.TimeoutException expired){
   task.cancel(true);
  }catch(InterruptedException interrupted){
   task.cancel(true);
   Thread.currentThread().interrupt();
   return null;
  }catch(java.util.concurrent.ExecutionException failed){
   if(failed.getCause() instanceof Error error)throw error;
   failOffline(work,"INTERNAL_ERROR");return null;
  }
  failOffline(work,"DEADLINE_EXCEEDED");return null;
 }
 SyntheticTools.Outcome localTime(Dispatch work,CallProof proof,OfflineLoop.TimeCall call,int position,Supplier<Instant> source){
  var digest=toolDigest("get_time",Map.of("timezone",call.zone().getId()));
  var now=invokeTool(work,proof,position,call.id(),"get_time",digest,source);
  if(now==null)return null;
  return offlineStep(work,locked->{
   var local=now.atZone(call.zone());
   var data=new OfflineLoop.TimeResult(now.toString(),local.toOffsetDateTime().toString(),
     local.getDayOfWeek().name(),call.zone().getId());
   var result=new SyntheticTools.Outcome(call.id(),"get_time","SUCCESS",data,java.util.List.of(),now.toString(),null,null);
   var frozen=frozenByClaim.get(work.claim()).frozen();
   jdbc.sql("""
    INSERT INTO offline_tool_result(reservation_id,ordinal,position,call_id,tool_name,request_digest,result_digest,lineage_digest)
    VALUES (?,?,?,?,'get_time',?,?,?)
    """).params(work.reservationId(),proof.ordinal(),position,call.id(),
      digest,
      com.jellyai.context.RecallCatalog.digest(new tools.jackson.databind.json.JsonMapper().writeValueAsString(result)),
      frozen.lineageDigest()).update();
   return result;
  });
 }
 SyntheticTools.Request project(Dispatch work,ModelGateway.ToolCall call){
  return offlineStep(work,locked->{
   String area=jdbc.sql("SELECT area_ref FROM settings WHERE owner=?")
    .param(work.claim().owner()).query(String.class).optional().orElse(null);
   if("web_fetch".equals(call.name())&&call.arguments().containsKey("sourceId")){
    var registration=sources.getOrDefault(work.claim(),Map.of()).get("S1");
    if(registration==null||!FixtureReader.URL.equals(registration.source().url()))throw new IllegalArgumentException();
   }
   return SyntheticTools.plan(call,locked.row().text(),area,
     clock.instant().atZone(ZoneId.of(locked.policy().timezone())).toLocalDate());
  });
 }
 private record Registration(int position,SyntheticTools.Source source){}
 private final Map<Claim,Map<String,Registration>> sources=new ConcurrentHashMap<>();
 private boolean sourcesFresh(Claim claim,Instant now){
  return sources.getOrDefault(claim,Map.of()).values().stream()
   .map(Registration::source).allMatch(s->s.validUntil()==null||now.isBefore(Instant.parse(s.validUntil())));
 }
 private boolean sourcesIntact(Dispatch work){
  var expected=sources.get(work.claim());
  if(expected==null)return true;
  var json=new tools.jackson.databind.json.JsonMapper();
  var rows=jdbc.sql("SELECT source_id,metadata_digest,position FROM offline_source WHERE reservation_id=? FOR SHARE")
    .param(work.reservationId()).query((rs,n)->{
     var binding=expected.get(rs.getString(1));
     return binding!=null&&binding.position()==rs.getInt(3)&&rs.getString(2).equals(
       com.jellyai.context.RecallCatalog.digest(json.writeValueAsString(binding.source())));
    }).list();
  return rows.size()==expected.size()&&!rows.contains(false);
 }
 Object external(Dispatch work,CallProof proof,SyntheticTools.Request call,int position,
                 java.util.function.Consumer<Map<String,Object>> capture){
  var digest=toolDigest(call.name(),call.fields());
  var reply=invokeTool(work,proof,position,call.id(),call.name(),digest,()->SyntheticTools.execute(call,clock.instant(),capture));
  if(reply==null)return null;
  return offlineStep(work,locked->{
   var json=new tools.jackson.databind.json.JsonMapper();
   var frozen=frozenByClaim.get(work.claim()).frozen();
   jdbc.sql("""
    INSERT INTO offline_tool_result(reservation_id,ordinal,position,call_id,tool_name,request_digest,result_digest,lineage_digest)
    VALUES (?,?,?,?,?,?,?,?)
    """).params(work.reservationId(),proof.ordinal(),position,call.id(),call.name(),
      digest,
      com.jellyai.context.RecallCatalog.digest(json.writeValueAsString(reply.value())),frozen.lineageDigest()).update();
   var source=reply.source();
   if(source!=null){
    var registry=sources.computeIfAbsent(work.claim(),ignored->new ConcurrentHashMap<>());
    var previous=registry.putIfAbsent(source.sourceId(),new Registration(position,source));
    if(previous==null)jdbc.sql("""
     INSERT INTO offline_source(reservation_id,position,source_id,metadata_digest) VALUES (?,?,?,?)
     """).params(work.reservationId(),position,source.sourceId(),
       com.jellyai.context.RecallCatalog.digest(json.writeValueAsString(source))).update();
    else if(!previous.source().equals(source)){terminal(locked.row(),"FAILED","INTERNAL_ERROR");return null;}
   }
   return reply.value();
  });
 }
 private record Rebuilt(CallProof previous,SyntheticContext.Envelope envelope){}
 private final Map<Claim,Rebuilt> rebuilt=new ConcurrentHashMap<>();
 SyntheticContext.Envelope rebuild(Dispatch work,CallProof previous,List<? extends OfflineLoop.Plan> batch,List<?> results){
  if(batch.isEmpty()||results.size()<batch.size())return null;
  var ids=batch.stream().map(OfflineLoop.Plan::id).toList();
  var next=offlineStep(work,locked->{
   var registered=jdbc.sql("""
    SELECT call_id FROM offline_tool_result WHERE reservation_id=? AND ordinal=? ORDER BY position FOR SHARE
    """).params(work.reservationId(),previous.ordinal()).query(String.class).list();
   if(!registered.equals(ids)){terminal(locked.row(),"CANCELLED",null);return null;}
   var fresh=context.assemble(locked.row().text(),locked.policy().timezone(),locked.policy().locale());
   var json=new tools.jackson.databind.json.JsonMapper();
   var root=(tools.jackson.databind.node.ObjectNode)json.readTree(work.envelope().serialized());
   root.set("runtime",json.readTree(fresh.serialized()).get("runtime"));
   root.set("toolResults",json.valueToTree(results));
   var body=json.writeValueAsString(root);
   int bytes=body.getBytes(StandardCharsets.UTF_8).length;
   if(bytes>12000){terminal(locked.row(),"FAILED","BUDGET_EXCEEDED");return null;}
   return new SyntheticContext.Envelope(body,bytes,fresh.identityVersion(),fresh.identityHash());
  });
  if(next!=null)rebuilt.put(work.claim(),new Rebuilt(previous,next));
  return next;
 }
 public record CallProof(Claim claim,UUID reservation,int ordinal,long epoch,String digest,int input,int output,UUID id){}
 public boolean initiateContinuation(Dispatch work,CallProof previous,SyntheticContext.Envelope next,
                                     java.util.concurrent.FutureTask<?> invocation){
  if(work==null||previous==null||next==null||invocation==null||invocation.isDone()
      ||previous.ordinal()<1||previous.ordinal()>=4||previous.output()<0||previous.output()>2000
      ||previous.id()==null||!work.claim().equals(previous.claim())
      ||!work.reservationId().equals(previous.reservation())
      ||next.serialized()==null||next.units()<1||next.units()>12000
      ||next.serialized().getBytes(StandardCharsets.UTF_8).length!=next.units()
      ||!work.envelope().identityHash().equals(next.identityHash())
      ||!work.envelope().identityVersion().equals(next.identityVersion()))return false;
  var claim=work.claim();
  return withOwner(claim.owner(),()->{
   var admitted=frozenByClaim.get(claim);
   if(admitted==null||!work.equals(admitted.dispatch())||!new Rebuilt(previous,next).equals(rebuilt.get(claim)))return false;
   Permit permit=tx.execute(status->{
    var locked=lock(claim.owner(),claim.attemptId());
    if(locked==null||!current(locked.row(),claim)||!guard(locked))return null;
    var row=locked.row();
    if(!Objects.equals(row.reservationId(),previous.reservation())||row.epoch()!=previous.epoch()
       ||!row.reservationState().equals("RESERVED")||offlineHold(row).isEmpty())return null;
    if(!validFrozen(locked)){terminal(row,"CANCELLED",null);return null;}
    if(!guard(locked))return null;
    var bindings=new RoundBindings(jdbc);
    var lineage=admitted.frozen().lineageDigest();
    if(!bindings.matchesRequest(previous.reservation(),previous.ordinal()+1,lineage,next)){
     terminal(row,"CANCELLED",null);return null;
    }
    lockProof(previous.id());
    int accepted=jdbc.sql("""
     UPDATE offline_call c SET proof_id=?,output_bytes=?
     WHERE reservation_id=? AND ordinal=? AND lease_token=? AND epoch=? AND request_digest=?
     AND input_bytes=? AND crossing_at IS NOT NULL
     AND (observed_output IS NULL OR observed_output=?)
     AND ((proof_id IS NULL AND NOT EXISTS(SELECT 1 FROM offline_call WHERE proof_id=?))
       OR (proof_id=? AND output_bytes=?))
     AND NOT EXISTS(SELECT 1 FROM offline_call n WHERE n.reservation_id=c.reservation_id AND n.ordinal>c.ordinal)
     """).params(previous.id(),previous.output(),previous.reservation(),previous.ordinal(),claim.token(),
       previous.epoch(),previous.digest(),previous.input(),previous.output(),previous.id(),previous.id(),previous.output()).update();
    if(accepted!=1)return null;
    jdbc.sql("""
     INSERT INTO offline_call(reservation_id,ordinal,lease_token,epoch,request_digest,input_bytes,crossing_at)
     VALUES (?,?,?,?,?,?,clock_timestamp())
     """).params(previous.reservation(),previous.ordinal()+1,claim.token(),row.epoch(),
       com.jellyai.context.RecallCatalog.digest(next.serialized()),next.units()).update();
    bindings.append(previous.reservation(),previous.ordinal()+1,lineage,
      com.jellyai.context.RecallCatalog.digest(next.serialized()));
    return new Permit(row.deadline(),row.leaseUntil(),true);
   });
   if(permit==null)return false;
   rebuilt.remove(claim);
   if(!freshPermit(claim,permit)){endExpiredPermit(claim);return false;}
   Thread.startVirtualThread(invocation);
   return true;
  });
 }
 public boolean reconcileContinuation(CallProof proof){
  if(proof==null||proof.claim()==null||proof.claim().owner()==null||proof.ordinal()<2||proof.ordinal()>4)return false;
  var claim=proof.claim();
  return withOwner(claim.owner(),()->tx.execute(status->{
   var day=jdbc.sql("""
    SELECT h.day_utc FROM offline_chat_hold h JOIN attempt a ON a.owner=h.owner AND a.id=h.attempt_id
    WHERE h.owner=? AND h.attempt_id=? AND h.reservation_id=? AND h.settled_units IS NOT NULL
    AND a.status IN ('FAILED','CANCELLED','COMPLETED')
    """).params(claim.owner(),claim.attemptId(),proof.reservation()).query(LocalDate.class).optional();
   if(day.isEmpty())return false;
   jdbc.sql("SELECT day_utc FROM usage_day WHERE owner=? AND day_utc=? FOR UPDATE")
    .params(claim.owner(),day.get()).query(LocalDate.class).single();
   boolean valid=proof.id()!=null&&proof.output()>=0&&proof.output()<=2000&&jdbc.sql("""
    SELECT EXISTS(SELECT 1 FROM offline_call WHERE reservation_id=? AND ordinal=?
     AND lease_token=? AND epoch=? AND request_digest=? AND input_bytes=? AND crossing_at IS NOT NULL
     AND (observed_output IS NULL OR observed_output=?)
     AND (proof_id IS NULL OR (proof_id=? AND output_bytes=?)))
    """).params(proof.reservation(),proof.ordinal(),claim.token(),proof.epoch(),proof.digest(),
      proof.input(),proof.output(),proof.id(),proof.output()).query(Boolean.class).single();
   if(valid){
    lockProof(proof.id());
    if(jdbc.sql("SELECT EXISTS(SELECT 1 FROM offline_call WHERE reservation_id=? AND ordinal=? AND proof_id=?)")
       .params(proof.reservation(),proof.ordinal(),proof.id()).query(Boolean.class).single())return false;
    valid=!jdbc.sql("SELECT EXISTS(SELECT 1 FROM offline_call WHERE proof_id=?)").param(proof.id()).query(Boolean.class).single();
   }
   if(!valid){
    jdbc.sql("UPDATE offline_call SET review_required=true WHERE reservation_id=? AND ordinal=?")
     .params(proof.reservation(),proof.ordinal()).update();
    return false;
   }
   if(jdbc.sql("UPDATE offline_call SET proof_id=?,output_bytes=? WHERE reservation_id=? AND ordinal=? AND proof_id IS NULL")
      .params(proof.id(),proof.output(),proof.reservation(),proof.ordinal()).update()!=1)return false;
   int refund=14000-proof.input()-proof.output();
   if(jdbc.sql("UPDATE offline_chat_hold SET settled_units=settled_units-? WHERE reservation_id=? AND settled_units>=14000")
      .params(refund,proof.reservation()).update()!=1||
      jdbc.sql("UPDATE usage_day SET used_units=used_units-?,version=version+1 WHERE owner=? AND day_utc=? AND used_units>=14000")
      .params(refund,claim.owner(),day.get()).update()!=1)throw new IllegalStateException("Missing conservative charge");
   return true;
  }));
 }
 private boolean acceptFirstEvidence(Row row,Dispatch work,ModelGateway.Result result,long known){
  var envelope=work.envelope();
  var usage=result==null?null:result.usage();
  if(usage!=null&&usage.kind()==ModelGateway.UsageKind.UNKNOWN&&row.reservationState().equals("SETTLED_KNOWN"))return false;
  if(row.state().equals("COMPLETED")&&known>=0){
   var committed=jdbc.sql("SELECT content FROM message WHERE owner=? AND attempt_id=? AND role='ASSISTANT'")
     .params(row.owner(),row.id()).query(String.class).optional();
   if(result.kind()!=ModelGateway.Kind.COMPLETE||committed.isEmpty()||!committed.get().equals(result.text())){
    jdbc.sql("UPDATE offline_call SET review_required=true WHERE reservation_id=? AND ordinal=1")
     .param(row.reservationId()).update();
    return false;
   }
  }
  UUID id=known>=0?usage.proofId():null;
  Integer observed=result!=null&&result.kind()==ModelGateway.Kind.COMPLETE&&validText(result.text())
    ?result.text().getBytes(StandardCharsets.UTF_8).length:null;
  boolean bound=envelope.serialized()!=null&&Objects.equals(row.identityHash(),envelope.identityHash())
   &&Objects.equals(row.identityVersion(),envelope.identityVersion());
  if(bound&&observed!=null)jdbc.sql("""
   UPDATE offline_call SET observed_output=?
   WHERE reservation_id=? AND ordinal=1 AND lease_token=? AND epoch=? AND request_digest=?
    AND input_bytes=? AND crossing_at IS NOT NULL AND observed_output IS NULL AND proof_id IS NULL
   """).params(observed,row.reservationId(),row.token(),row.epoch(),
     com.jellyai.context.RecallCatalog.digest(envelope.serialized()),envelope.units()).update();
  if(id!=null)lockProof(id);
  boolean valid=bound
   &&(usage==null||usage.kind()!=ModelGateway.UsageKind.KNOWN||id!=null)
   &&(observed==null||observed<=2000)
   &&jdbc.sql("""
    UPDATE offline_call c SET observed_output=coalesce(observed_output,cast(? AS integer)),
     proof_id=coalesce(proof_id,cast(? AS uuid)),output_bytes=coalesce(output_bytes,cast(? AS integer))
    WHERE reservation_id=? AND ordinal=1
     AND NOT EXISTS(SELECT 1 FROM offline_call n WHERE n.reservation_id=c.reservation_id AND n.ordinal>1)
     AND lease_token=? AND epoch=? AND request_digest=? AND input_bytes=? AND crossing_at IS NOT NULL
     AND (observed_output IS NULL OR observed_output=coalesce(cast(? AS integer),observed_output))
     AND (output_bytes IS NULL OR output_bytes=coalesce(cast(? AS integer),output_bytes))
     AND (proof_id IS NULL OR proof_id=?)
     AND NOT EXISTS(SELECT 1 FROM offline_call n WHERE n.proof_id=? AND (n.reservation_id,n.ordinal)<>(c.reservation_id,c.ordinal))
    """).params(observed,id,known>=0?usage.outputUnits():null,row.reservationId(),row.token(),row.epoch(),
      com.jellyai.context.RecallCatalog.digest(envelope.serialized()),envelope.units(),
      known>=0?usage.outputUnits():observed,known>=0?usage.outputUnits():observed,id,id).update()==1;
  if(!valid)jdbc.sql("UPDATE offline_call SET review_required=true WHERE reservation_id=? AND ordinal=1")
   .param(row.reservationId()).update();
  return valid;
 }
 private Optional<Hold> offlineHold(Row row){
  return jdbc.sql("SELECT reservation_id,day_utc FROM offline_chat_hold WHERE owner=? AND attempt_id=?")
   .params(row.owner(),row.id()).query((r,i)->new Hold(r.getObject(1,UUID.class),r.getObject(2,LocalDate.class))).optional();
 }
 private void settleOutcome(Row row,long known,Integer output){
  boolean reserved=row.reservationState().equals("RESERVED"),correction=row.reservationState().equals("SETTLED_CONSERVATIVE")&&known>=0;
  if(!reserved&&!correction)return;
  long charge=known>=0?known:row.dispatched()?14000:0;
  long reserveDelta=reserved?-14000:0,usedDelta=charge-(reserved?0:row.chargedUnits());
  if(offlineHold(row).isPresent()){
   // The legacy attempt columns describe only ordinal one. The hold covers all calls.
   var first=jdbc.sql("SELECT output_bytes FROM offline_call WHERE reservation_id=? AND ordinal=1 AND proof_id IS NOT NULL")
    .param(row.reservationId()).query(Integer.class).optional();
   if(first.isPresent()){
    output=first.get();
    known=charge=row.inputUnits()+output;
   }
   long total=jdbc.sql("""
    SELECT sum(CASE WHEN no_handoff_id IS NOT NULL THEN 0
                    WHEN proof_id IS NOT NULL THEN input_bytes+output_bytes ELSE ceiling END)
    FROM offline_call WHERE reservation_id=? HAVING count(*)=max(ordinal)
    """).param(row.reservationId()).query(Long.class).single();
   Long previous=reserved?null:jdbc.sql("SELECT settled_units FROM offline_chat_hold WHERE reservation_id=? FOR UPDATE")
    .param(row.reservationId()).query(Long.class).single();
   reserveDelta=reserved?-56000:0;
   usedDelta=total-(reserved?0:previous);
   int closed=jdbc.sql("""
    UPDATE offline_chat_hold SET settled_units=?
    WHERE owner=? AND attempt_id=? AND reservation_id=? AND day_utc=?
    AND settled_units IS NOT DISTINCT FROM CAST(? AS bigint)
    """).params(total,row.owner(),row.id(),row.reservationId(),row.reservationDay(),previous).update();
   if(closed!=1)throw new IllegalStateException("Offline settlement changed");
  }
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
   if(offlineHold(row).isPresent()&&!closePending(row,dispatch))return null;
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
  sources.remove(work.claim());
  waitingForStart.remove(work.claim(),work.reservationId());
  frozenByClaim.remove(work.claim());
  rebuilt.remove(work.claim());
 }
 private record Admission(Dispatch dispatch,RecallBindings.Frozen frozen,boolean offline){}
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
    var hold=offlineHold(row);
    if(hold.isEmpty()&&jdbc.sql("UPDATE usage_day SET reserved_units=reserved_units+14000,version=version+1 WHERE owner=? AND day_utc=? AND used_units+reserved_units+14000<=140000").params(row.owner(),locked.reserveDay()).update()!=1){terminal(row,"FAILED","BUDGET_EXCEEDED");return Optional.empty();}
    UUID reservation=hold.map(Hold::id).orElseGet(UUID::randomUUID);
    jdbc.sql("INSERT INTO attempt_evidence(owner,attempt_id,evidence_id,use_purpose) VALUES (?,?,?,'CURRENT_INPUT') ON CONFLICT DO NOTHING").params(row.owner(),row.id(),locked.source().id()).update();
    if(jdbc.sql("UPDATE attempt SET reservation_id=?,reservation_day=?,reserved_units=14000,reservation_state='RESERVED',dispatch_permitted=true,usage_input=? WHERE owner=? AND id=? AND lease_token=? AND status='RUNNING' AND dispatch_permitted=false AND reservation_id IS NULL").params(reservation,locked.reserveDay(),envelope.units(),row.owner(),row.id(),claim.token()).update()!=1)throw new IllegalStateException("Admission changed while locked");
    var frozen=new RecallBindings(jdbc).bind(row.owner(),row.id(),reservation,claim.token(),row.epoch(),locked.source().id(),packed);
    if(hold.isPresent())jdbc.sql("""
     INSERT INTO offline_call(reservation_id,ordinal,lease_token,epoch,request_digest,input_bytes)
     VALUES (?,1,?,?,?,?)
     """).params(reservation,claim.token(),row.epoch(),
       com.jellyai.context.RecallCatalog.digest(envelope.serialized()),envelope.units()).update();
    return Optional.of(new Admission(new Dispatch(claim,envelope,row.deadline(),Duration.between(clock.instant(),row.deadline()).toNanos(),reservation),frozen,hold.isPresent()));
   });
   admitted.ifPresent(a->frozenByClaim.put(claim,a));return admitted.map(Admission::dispatch);
  });
 }
 private record Row(UUID id,UUID owner,UUID timeline,UUID turn,UUID message,String text,String state,long epoch,Instant deadline,UUID token,Instant leaseUntil,String identityVersion,String identityHash,UUID reservationId,LocalDate reservationDay,String reservationState,long chargedUnits,Integer inputUnits,Integer outputUnits,boolean dispatched,long reconciliationVersion){}
 private record Locked(Row row,OwnerPolicies.Policy policy,UserEvidence.Source source,LocalDate reserveDay,boolean invalidated){}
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
   if(admitted.offline()){
    if(renewPermit(claim,dispatch)==null)return false;
   }else if(!renew(claim))return false;
   var permit=jdbc.sql("SELECT deadline_at,lease_until FROM attempt WHERE owner=? AND id=? AND lease_token=? AND reservation_id=? AND status='RUNNING'").params(claim.owner(),claim.attemptId(),claim.token(),dispatch.reservationId()).query((r,n)->new Permit(r.getTimestamp(1).toInstant(),r.getTimestamp(2).toInstant(),true)).optional().orElse(null);if(permit==null)return false;
   // No SQL follows this fresh temporal decision before irrevocable thread start.
   if(!freshPermit(claim,permit)){endExpiredPermit(claim);return false;}
   if(!waitingForStart.remove(claim,dispatch.reservationId()))return false;
   Thread.startVirtualThread(invocation);return true;
  });
 }
 private record Permit(Instant deadline,Instant lease,boolean bound){}
 public boolean renew(Claim claim){return withOwner(claim.owner(),()->{
  var permit=renewPermit(claim,null);if(permit==null)return false;if(freshPermit(claim,permit))return true;endExpiredPermit(claim);return false;
 });}
 private Permit renewPermit(Claim claim,Dispatch starting){return tx.execute(status->{
  var locked=lock(claim.owner(),claim.attemptId());if(locked==null||!current(locked.row(),claim)||!guard(locked))return null;
  if(locked.row().reservationId()!=null&&!validFrozen(locked)){terminal(locked.row(),"CANCELLED",null);return null;}
  // Frozen lineage checks can outlast the prior lease. Validate at the renewal instant.
  Instant renewal=clock.instant();
  if(!guard(locked,renewal))return null;
  Instant lease=renewal.plusSeconds(30).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
  jdbc.sql("UPDATE attempt SET lease_until=? WHERE owner=? AND id=? AND lease_token=? AND status='RUNNING'").params(Timestamp.from(lease),claim.owner(),claim.attemptId(),claim.token()).update();
  var permit=new Permit(locked.row().deadline(),lease,locked.row().reservationId()!=null);
  if(!freshPermit(claim,permit)){terminal(locked.row(),"CANCELLED",null);return null;}
  if(starting!=null&&offlineHold(locked.row()).isPresent()){
   int marked=jdbc.sql("""
    UPDATE offline_call SET crossing_at=clock_timestamp()
    WHERE reservation_id=? AND ordinal=1 AND lease_token=? AND epoch=? AND request_digest=?
    AND crossing_at IS NULL AND no_handoff_id IS NULL
    """).params(starting.reservationId(),claim.token(),locked.row().epoch(),
      com.jellyai.context.RecallCatalog.digest(starting.envelope().serialized())).update();
   if(marked!=1)return null;
  }
  return permit;
 });}
 private boolean freshPermit(Claim claim,Permit permit){
  Instant now=clock.instant();if(!now.isBefore(permit.deadline())||!now.isBefore(permit.lease()))return false;
  var admitted=frozenByClaim.get(claim);return !permit.bound()||(admitted!=null&&sourcesFresh(claim,now)&&com.jellyai.context.RecallContext.temporal(admitted.frozen().units(),now));
 }
 private void endExpiredPermit(Claim claim){tx.executeWithoutResult(status->{
  var locked=lock(claim.owner(),claim.attemptId());if(locked==null||!current(locked.row(),claim))return;var denied=denial(locked);terminal(locked.row(),denied==null?"CANCELLED":denied.state(),denied==null?null:denied.code());
 });}
 private boolean validFrozen(Locked locked){
  var row=locked.row();var admitted=frozenByClaim.get(new Claim(row.owner(),row.id(),row.token()));if(admitted==null)return false;var frozen=admitted.frozen();
  if(admitted.offline()&&(!sourcesFresh(admitted.dispatch().claim(),clock.instant())||!sourcesIntact(admitted.dispatch())
    ||!new RoundBindings(jdbc).intact(frozen.reservation(),frozen.lineageDigest())))return false;
  return row.epoch()==frozen.epoch()&&Objects.equals(row.reservationId(),frozen.reservation())&&row.deadline().equals(admitted.dispatch().deadline())&&new RecallBindings(jdbc).valid(frozen)&&new com.jellyai.context.RecallContext(jdbc,policies,clock).valid(row.owner(),frozen.units(),clock.instant());
 }
 private boolean current(Row row,Claim claim){return row.state().equals("RUNNING")&&Objects.equals(row.token(),claim.token())&&row.owner().equals(claim.owner());}
 private boolean eligible(Locked locked){
  return !locked.invalidated()&&locked.row().epoch()==locked.policy().epoch()
    &&locked.source()!=null&&locked.source().state().equals("ACTIVE");
 }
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
 private boolean closePending(Row row,Dispatch dispatch){
  var claim=new Claim(row.owner(),row.id(),row.token());
  var admitted=frozenByClaim.get(claim);
  if(admitted==null||!row.reservationId().equals(waitingForStart.get(claim))
     ||(dispatch!=null&&!admitted.dispatch().equals(dispatch)))return false;
  return jdbc.sql("""
   UPDATE offline_call SET no_handoff_id=?
   WHERE reservation_id=? AND ordinal=1 AND lease_token=? AND epoch=? AND request_digest=?
   AND crossing_at IS NULL AND no_handoff_id IS NULL
   """).params(UUID.randomUUID(),row.reservationId(),row.token(),row.epoch(),
     com.jellyai.context.RecallCatalog.digest(admitted.dispatch().envelope().serialized())).update()==1;
 }
 private void settleUnknown(Row row){
  if(row.dispatched() && row.reservationId()!=null &&
     row.reservationId().equals(waitingForStart.get(new Claim(row.owner(),row.id(),row.token())))&&
     (offlineHold(row).isEmpty()||closePending(row,null))){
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
    reserveDay=offlineHold(row).map(Hold::day).orElseGet(()->now.atZone(ZoneOffset.UTC).toLocalDate());days.add(reserveDay);
    jdbc.sql("INSERT INTO usage_day(owner,day_utc) VALUES (?,?) ON CONFLICT DO NOTHING").params(owner,reserveDay).update();
   }
  }
  for(var day:days)jdbc.sql("SELECT day_utc FROM usage_day WHERE owner=? AND day_utc=? FOR UPDATE").params(owner,day).query(LocalDate.class).single();
  jdbc.sql("SELECT id FROM timeline WHERE owner=? AND id=? FOR UPDATE").params(owner,row.timeline()).query(UUID.class).optional().orElseThrow(()->new ConversationFault(503,"OWNER_STATE_INVALID"));
  jdbc.sql("SELECT id FROM turn WHERE owner=? AND id=? FOR UPDATE").params(owner,row.turn()).query(UUID.class).single();
  row=find(attempt,owner,true).orElseThrow();
  var source=evidence.lockChatSource(owner,row.message()).orElse(null);
  boolean invalidated=jdbc.sql("""
   SELECT EXISTS(SELECT 1 FROM attempt a JOIN offline_chat_hold h ON h.owner=a.owner AND h.attempt_id=a.id
    WHERE a.owner=? AND a.id=? AND a.privacy_invalid)
   """).params(owner,attempt).query(Boolean.class).single();
  return new Locked(row,policy,source,reserveDay,invalidated);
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
