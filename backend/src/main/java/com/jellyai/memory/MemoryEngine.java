package com.jellyai.memory;
import com.jellyai.account.*;
import com.jellyai.evidence.*;
import com.jellyai.gateway.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;
/** Bounded single-instance synthetic worker. Result waits never hold SQL locks or OwnerFence. */
@Service
public class MemoryEngine {
 private record Job(UUID id,UUID owner,UUID source,long seq,String state,String phase,Instant due,int ordinal,Instant deadline,UUID token,Instant lease,long epoch,long revision,long cursor,Instant observed,UUID message,long documentVersion){}
 private record Work(Job job,SynthesisSources.Meta source,String text,boolean permitsClaim){}
 private record Timer(long start,long budget){}
 private record TimerKey(UUID owner,UUID job,int ordinal){}
 private record Dispatch(Work work,MemoryGateway.Request request,int ordinal,int call,Instant deadline,Timer timer){}
 private final JdbcClient jdbc;private final TransactionTemplate tx;private final OwnerPolicies policies;private final OwnerFence fence;private final SyntheticMemoryFixtures fixtures;private final MemoryGateway gateway;private final Clock clock;private final LongSupplier nanos;private final SynthesisSources sources;private final UserEvidence evidence;
 private final AtomicBoolean busy=new AtomicBoolean();private final Map<TimerKey,Timer> timers=new ConcurrentHashMap<>();private UUID lastOwner;
 @org.springframework.beans.factory.annotation.Autowired
 public MemoryEngine(JdbcClient j,PlatformTransactionManager m,OwnerPolicies p,OwnerFence f,SyntheticMemoryFixtures fixtures,MemoryGateway g,Clock c){this(j,m,p,f,fixtures,g,c,System::nanoTime);}
 public MemoryEngine(JdbcClient j,PlatformTransactionManager m,OwnerPolicies p,OwnerFence f,SyntheticMemoryFixtures fixtures,MemoryGateway g,Clock c,LongSupplier n){jdbc=j;tx=new TransactionTemplate(m);policies=p;fence=f;this.fixtures=fixtures;gateway=g;clock=c;nanos=n;sources=new SynthesisSources(j,p);evidence=new UserEvidence(j,p);}
 private <T>T locked(UUID owner,Supplier<T> operation){return fence.withOwner(owner,()->{
  try{return tx.execute(s->operation.get());}finally{reclaimClosedTimers(owner);}
 });}
 private void reclaimClosedTimers(UUID owner){
  if(timers.keySet().stream().noneMatch(k->k.owner().equals(owner)))return;
  // Read durable state only after transaction completion, including rollback or an
  // unknown commit response. Never infer closure from an attempted SQL update.
  try{
   var live=new HashSet<>(jdbc.sql("SELECT id,ordinal FROM memory_job WHERE owner=? AND (state='RUNNING' OR (state='RETRY_WAIT' AND phase='BEFORE_REPAIR'))").param(owner).query((r,n)->new TimerKey(owner,r.getObject("id",UUID.class),r.getInt("ordinal"))).list());
   timers.keySet().removeIf(k->k.owner().equals(owner)&&!live.contains(k));
  }catch(RuntimeException unavailable){
   // Uncertain durable state must preserve monotonic protection. The next owner
   // transaction retries reclamation; the original transaction error is preserved.
  }
 }
 public void tick(){
  if(!busy.compareAndSet(false,true))return;
  try{
   var owners=new ArrayList<>(jdbc.sql("SELECT owner FROM settings WHERE auto_enabled=true ORDER BY owner").query(UUID.class).list());
   if(lastOwner!=null){int i=owners.indexOf(lastOwner);if(i>=0)Collections.rotate(owners,-i-1);}
   for(UUID owner:owners){
    recover(owner);long cursor=cursor(owner);var scanned=evidence.scanCommitted(owner,cursor,1);
    long highWater=jdbc.sql("SELECT next_source_seq-1 FROM settings WHERE owner=?").param(owner).query(Long.class).single();
    if(scanned.isEmpty()&&highWater>cursor)evidence.scanCommitted(owner,cursor,1);
    Work work=locked(owner,()->claim(owner,cursor,highWater));
    if(work!=null){lastOwner=owner;run(work);break;}
   }
  }finally{busy.set(false);}
 }
 private Work claim(UUID owner,long expectedCursor,long highWater){
  var policy=policies.lock(owner).orElse(null);if(policy==null||!policy.autoEnabled())return null;
  long cursor=cursor(owner),high=jdbc.sql("SELECT next_source_seq-1 FROM settings WHERE owner=?").param(owner).query(Long.class).single();if(cursor!=expectedCursor||cursor>=Math.min(high,highWater))return null;
  var job=jdbc.sql("SELECT * FROM memory_job WHERE owner=? AND source_seq=? FOR UPDATE").params(owner,cursor+1).query(this::row).optional().orElse(null);Instant now=clock.instant();
  if(job!=null){if(Set.of("COMPLETED","FAILED").contains(job.state()))throw new IllegalStateException("Terminal cursor integrity fault");if(job.token()!=null&&now.isBefore(job.lease()))return null;if(job.state().equals("RETRY_WAIT")&&now.isBefore(job.due()))return null;}
  var source=sources.lock(owner,cursor+1).orElse(null);if(source==null)return null;
  String reason=SynthesisSources.eligibility(source,now);if("INTEGRITY_FAULT".equals(reason))return null;
  if(job==null){UUID id=UUID.randomUUID();jdbc.sql("INSERT INTO memory_job(id,owner,source_id,source_seq,epoch,source_revision,expected_cursor,observed_at,message_id,document_version,created_at,updated_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)").params(id,owner,source.id(),source.sequence(),policy.epoch(),source.revision(),cursor,stamp(source.observed()),source.message(),documentVersion(owner),stamp(now),stamp(now)).update();job=find(owner,id);}
  if(reason!=null){terminal(job,source,reason.equals("EXPIRED")?"GAP":"SKIP",reason,null);return null;}
  if(job.phase().equals("BEFORE_REPAIR")&&(!snapshot(job,source,policy)||!remaining(job))){retry(job,now);return null;}
  var fixture=fixtures.find(owner,source.id()).orElse(null);
  if(fixture==null||fixture.excluded()){terminal(job,source,"SKIP",fixture==null?"UNREGISTERED":"CLASSIFICATION_DENIED",null);return null;}
  String text=sources.consume(source,now).orElse(null);
  if(!Objects.equals(text,fixture.input())){terminal(job,source,"SKIP","FIXTURE_MISMATCH",null);return null;}
  if(job.token()!=null&&job.ordinal()>0){retry(job,now);return null;}
  if(job.ordinal()>=4&&job.phase().equals("BEFORE_INITIAL")){terminal(job,source,"GAP","PROCESSING_EXHAUSTED",null);return null;}
  UUID token=UUID.randomUUID();long version=job.phase().equals("BEFORE_REPAIR")?job.documentVersion():documentVersion(owner);
  if(jdbc.sql("UPDATE memory_job SET state='RUNNING',lease_token=?,lease_until=?,epoch=?,source_revision=?,expected_cursor=?,observed_at=?,message_id=?,document_version=?,updated_at=? WHERE owner=? AND id=? AND (lease_until IS NULL OR lease_until<=?)").params(token,stamp(now.plusSeconds(90)),policy.epoch(),source.revision(),cursor,stamp(source.observed()),source.message(),version,stamp(now),owner,job.id(),stamp(now)).update()!=1)throw new IllegalStateException("Claim conflict");
  return new Work(find(owner,job.id()),source,text,fixture.permitsClaim());
 }
 private void run(Work work){
  Dispatch dispatch=locked(work.job().owner(),()->reserve(work));
  while(dispatch!=null){
   Dispatch call=dispatch;UUID owner=call.work().job().owner();
   var task=new FutureTask<ModelGateway.Result>(() -> {
    var result=gateway.synthesize(call.request(),call.deadline(),()->Thread.currentThread().isInterrupted()||expired(call));
    // A cancelled wait cannot erase a reliably keyed result that arrives later.
    // This only reconciles the original call bucket; publication still requires guard.
    settle(call,result,false);return result;
   });
   boolean started=fence.withOwner(owner,()->{
    var authorized=tx.execute(s->guard(call));if(authorized==null)return false;
    // SQL has ended; the owner fence still prevents policy/read-set mutation.
    Instant decision=clock.instant();
    if(expired(call,decision)||!live(authorized.job(),call.work().job().token(),decision)||SynthesisSources.eligibility(authorized.source(),decision)!=null)return false;
    Thread.startVirtualThread(task);return true;
   });
   if(!started){settle(call,null,true);close(call);return;}
   ModelGateway.Result result=null;
   try{
    long left=left(call);if(left>0)try{result=task.get(Math.min(left,20_000_000_000L),TimeUnit.NANOSECONDS);}catch(TimeoutException wait){
     boolean renewed=Boolean.TRUE.equals(locked(owner,()->{var valid=guard(call);if(valid==null)return false;return jdbc.sql("UPDATE memory_job SET lease_until=? WHERE owner=? AND id=? AND lease_token=?").params(stamp(clock.instant().plusSeconds(90)),owner,valid.job().id(),valid.job().token()).update()==1;}));
     if(renewed&&left(call)>0)result=task.get(left(call),TimeUnit.NANOSECONDS);
    }
   }catch(InterruptedException interrupted){Thread.currentThread().interrupt();}catch(ExecutionException|TimeoutException failure){/* unknown result */}finally{task.cancel(true);}
   settle(call,result,false);
   if(result==null||result.kind()!=ModelGateway.Kind.COMPLETE){close(call);return;}
   var verdict=new MemoryPlan().validate(result.text(),call.work().permitsClaim());
   if(verdict==MemoryPlan.Verdict.REPAIRABLE&&call.call()==1){
    dispatch=locked(owner,()->{var valid=guard(call);if(valid==null)return null;jdbc.sql("UPDATE memory_job SET phase='BEFORE_REPAIR',reason='SCHEMA_INVALID' WHERE owner=? AND id=? AND lease_token=?").params(owner,valid.job().id(),valid.job().token()).update();return reserve(new Work(find(owner,valid.job().id()),valid.source(),valid.text(),valid.permitsClaim()));});
    if(dispatch==null){var durable=find(owner,call.work().job().id());if(!durable.state().equals("RETRY_WAIT"))close(call);}continue;
   }
   if(verdict==MemoryPlan.Verdict.CREATE||verdict==MemoryPlan.Verdict.NOOP){
    try{boolean applied=Boolean.TRUE.equals(locked(owner,()->{var valid=guard(call);if(valid==null)return false;terminal(valid.job(),valid.source(),verdict==MemoryPlan.Verdict.CREATE?"PROCESSED":"NOOP",null,verdict==MemoryPlan.Verdict.CREATE?MemoryPlan.CLAIM:null);return true;}));if(!applied)close(call);}
    catch(RuntimeException ambiguous){var durable=find(owner,call.work().job().id());if(durable==null||!Set.of("COMPLETED","FAILED").contains(durable.state()))close(call);}
   }else close(call);
   return;
  }
 }
 private Dispatch reserve(Work expected){
  UUID owner=expected.job().owner();var policy=policies.lock(owner).orElse(null);if(policy==null||!policy.autoEnabled())return null;
  long reservationStarted=nanos.getAsLong();
  Instant now=clock.instant();LocalDate day=now.atOffset(ZoneOffset.UTC).toLocalDate();jdbc.sql("INSERT INTO memory_usage_day(owner,day_utc) VALUES (?,?) ON CONFLICT DO NOTHING").params(owner,day).update();
  int slots=jdbc.sql("SELECT slots FROM memory_usage_day WHERE owner=? AND day_utc=? FOR UPDATE").params(owner,day).query(Integer.class).single();
  var job=find(owner,expected.job().id());if(!live(job,expected.job().token(),now))return null;
  var source=sources.lock(owner,job.seq()).orElse(null);if(source==null||!snapshot(job,source,policy)||SynthesisSources.eligibility(source,now)!=null)return null;
  var fixture=fixtures.find(owner,source.id()).orElse(null);String text=fixture==null?null:sources.consume(source,now).orElse(null);
  if(fixture==null||fixture.excluded()||!Objects.equals(text,fixture.input())||!Objects.equals(text,expected.text()))return null;
  boolean repair=job.phase().equals("BEFORE_REPAIR");int ordinal=repair?job.ordinal():job.ordinal()+1,call=repair?2:1;if(ordinal>4||(repair&&!remaining(job)))return null;
  if(slots>=16){Instant due=day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();if(repair&&job.deadline().isBefore(due))due=job.deadline();waitFor(job,"QUOTA_EXHAUSTED",job.phase(),due);return null;}
  String json=tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(Map.of("schema","memory-v1","source","S1","document","d1","text",text));int input=json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;if(input>8000)return null;
  // PostgreSQL timestamps are microsecond-precision. Floor rather than round up the cap,
  // then use the persisted value as the dispatch identity on real nanosecond clocks.
  Instant deadline=repair?job.deadline():now.plusSeconds(30).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
  if(!repair&&jdbc.sql("UPDATE memory_job SET ordinal=?,deadline_at=?,updated_at=? WHERE owner=? AND id=? AND lease_token=? AND ordinal=?").params(ordinal,stamp(deadline),stamp(now),owner,job.id(),job.token(),job.ordinal()).update()!=1)throw new IllegalStateException("Ordinal conflict");
  jdbc.sql("INSERT INTO memory_call(owner,job_id,ordinal,call_ordinal,day_utc,state,input_bytes) VALUES (?,?,?,?,?,'RESERVED',?)").params(owner,job.id(),ordinal,call,day,input).update();
  if(jdbc.sql("UPDATE memory_usage_day SET slots=slots+1,reserved_bytes=reserved_bytes+10000 WHERE owner=? AND day_utc=? AND slots<16").params(owner,day).update()!=1)throw new IllegalStateException("Quota conflict");
  var updated=find(owner,job.id());Timer timer=timers.computeIfAbsent(key(updated),ignored->new Timer(reservationStarted,Math.min(30_000_000_000L,Math.max(0,Duration.between(now,deadline).toNanos()))));
  return new Dispatch(new Work(updated,source,text,fixture.permitsClaim()),new MemoryGateway.Request(json,input,repair?"SCHEMA_INVALID":null),ordinal,call,updated.deadline(),timer);
 }
 private Work guard(Dispatch call){
  var expected=call.work();var policy=policies.lock(expected.job().owner()).orElse(null);Instant now=clock.instant();if(policy==null||!policy.autoEnabled()||expired(call,now))return null;
  var job=find(expected.job().owner(),expected.job().id());if(!live(job,expected.job().token(),now)||job.ordinal()!=call.ordinal()||!Objects.equals(job.deadline(),call.deadline()))return null;
  var source=sources.lock(job.owner(),job.seq()).orElse(null);if(source==null||!source.equals(expected.source())||!snapshot(job,source,policy)||SynthesisSources.eligibility(source,now)!=null)return null;
  var fixture=fixtures.find(job.owner(),source.id()).orElse(null);if(fixture==null||fixture.excluded())return null;
  String text=sources.consume(source,now).orElse(null);return Objects.equals(text,expected.text())&&Objects.equals(text,fixture.input())?new Work(job,source,text,fixture.permitsClaim()):null;
 }
 private boolean snapshot(Job j,SynthesisSources.Meta s,OwnerPolicies.Policy p){return j.epoch()==p.epoch()&&j.cursor()==cursor(j.owner())&&j.seq()==j.cursor()+1&&j.source().equals(s.id())&&j.message().equals(s.message())&&j.observed().equals(s.observed())&&j.revision()==s.revision()&&j.documentVersion()==documentVersion(j.owner());}
 private boolean live(Job j,UUID token,Instant now){return j!=null&&j.state().equals("RUNNING")&&Objects.equals(j.token(),token)&&j.lease()!=null&&now.isBefore(j.lease());}
 private long left(Dispatch c){return c.timer().budget()-(nanos.getAsLong()-c.timer().start());}
 private boolean expired(Dispatch c){return expired(c,clock.instant());}
 private boolean expired(Dispatch c,Instant now){return !now.isBefore(c.deadline())||left(c)<=0;}
 private TimerKey key(Job j){return new TimerKey(j.owner(),j.id(),j.ordinal());}
 private boolean remaining(Job j){return remaining(j,clock.instant());}
 private boolean remaining(Job j,Instant now){if(j.deadline()==null)return false;long remaining=Duration.between(now,j.deadline()).toNanos();if(remaining<=0||remaining>30_000_000_000L)return false;var timer=timers.get(key(j));return timer==null||nanos.getAsLong()-timer.start()<timer.budget();}
 private void close(Dispatch call){locked(call.work().job().owner(),()->{UUID owner=call.work().job().owner();if(policies.lock(owner).isEmpty())return false;var job=find(owner,call.work().job().id());if(job==null||!job.state().equals("RUNNING")||!Objects.equals(job.token(),call.work().job().token())||job.ordinal()!=call.ordinal())return false;retry(job,clock.instant());return true;});}
 private void retry(Job job,Instant now){
  // Backoff/quota guard another dispatch, never a fresh terminal decision after attempt four.
  long delay=job.ordinal()>=4?0:job.ordinal()<=1?30:job.ordinal()==2?120:600;
  Instant due=now.plusSeconds(delay);LocalDate day=now.atOffset(ZoneOffset.UTC).toLocalDate();
  int slots=jdbc.sql("SELECT slots FROM memory_usage_day WHERE owner=? AND day_utc=?").params(job.owner(),day).query(Integer.class).optional().orElse(0);
  if(job.ordinal()<4&&slots>=16){var reset=day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();if(reset.isAfter(due))due=reset;}
  waitFor(job,"TRANSIENT_FAILURE","BEFORE_INITIAL",due);
 }
 private void waitFor(Job j,String reason,String phase,Instant due){if(jdbc.sql("UPDATE memory_job SET state='RETRY_WAIT',reason=?,phase=?,due_at=?,lease_token=NULL,lease_until=NULL,updated_at=? WHERE owner=? AND id=? AND state NOT IN('COMPLETED','FAILED')").params(reason,phase,stamp(due),stamp(clock.instant()),j.owner(),j.id()).update()!=1)throw new IllegalStateException("Wait conflict");}
 private void settle(Dispatch call,ModelGateway.Result result,boolean release){
  UUID owner=call.work().job().owner(),id=call.work().job().id();var day=jdbc.sql("SELECT day_utc FROM memory_call WHERE owner=? AND job_id=? AND ordinal=? AND call_ordinal=?").params(owner,id,call.ordinal(),call.call()).query(LocalDate.class).single();
  locked(owner,()->{jdbc.sql("SELECT owner FROM settings WHERE owner=? FOR UPDATE").param(owner).query(UUID.class).single();jdbc.sql("SELECT slots FROM memory_usage_day WHERE owner=? AND day_utc=? FOR UPDATE").params(owner,day).query(Integer.class).single();
   var old=jdbc.sql("SELECT state,charged_bytes FROM memory_call WHERE owner=? AND job_id=? AND ordinal=? AND call_ordinal=? FOR UPDATE").params(owner,id,call.ordinal(),call.call()).query((r,n)->Map.entry(r.getString(1),r.getInt(2))).single();
   int output=result!=null&&result.text()!=null?result.text().getBytes(java.nio.charset.StandardCharsets.UTF_8).length:0;boolean known=result!=null&&result.usage()!=null&&result.usage().kind()==ModelGateway.UsageKind.KNOWN&&Objects.equals(result.usage().inputUnits(),call.request().inputBytes())&&Objects.equals(result.usage().outputUnits(),output)&&output<=2000;
   if(!old.getKey().equals("RESERVED")&&!(old.getKey().equals("CONSERVATIVE")&&known))return false;
   int charge=release?0:known?call.request().inputBytes()+output:10000;String state=release?"RELEASED":known?"KNOWN":"CONSERVATIVE";
   jdbc.sql("UPDATE memory_call SET state=?,charged_bytes=?,output_bytes=? WHERE owner=? AND job_id=? AND ordinal=? AND call_ordinal=?").params(state,charge,known?output:null,owner,id,call.ordinal(),call.call()).update();
   jdbc.sql("UPDATE memory_usage_day SET slots=slots-?,reserved_bytes=reserved_bytes-?,charged_bytes=charged_bytes+? WHERE owner=? AND day_utc=?").params(release?1:0,old.getKey().equals("RESERVED")?10000:0,charge-old.getValue(),owner,day).update();return true;
  });
 }
 private void terminal(Job j,SynthesisSources.Meta source,String outcome,String reason,String text){
  Instant now=clock.instant();if(outcome.equals("PROCESSED")||outcome.equals("NOOP")){
   if(!remaining(j,now)||!now.isBefore(j.deadline())||!now.isBefore(j.lease())||SynthesisSources.eligibility(source,now)!=null)throw new IllegalStateException("Terminal authorization/deadline conflict");
  }
  if(text!=null){
   UUID document=jdbc.sql("SELECT id FROM memory_document WHERE owner=? FOR UPDATE").param(j.owner()).query(UUID.class).optional().orElse(null);
   if(document==null){document=UUID.randomUUID();jdbc.sql("INSERT INTO memory_document(id,owner) VALUES (?,?)").params(document,j.owner()).update();}else jdbc.sql("UPDATE memory_document SET version=version+1 WHERE owner=? AND id=?").params(j.owner(),document).update();
   UUID block=UUID.randomUUID();jdbc.sql("INSERT INTO memory_block(id,owner,document_id,job_id,source_id,text,observed_at,created_at) VALUES (?,?,?,?,?,?,?,?)").params(block,j.owner(),document,j.id(),source.id(),text,stamp(source.observed()),stamp(now)).update();jdbc.sql("INSERT INTO memory_block_source(owner,block_id,source_id) VALUES (?,?,?)").params(j.owner(),block,source.id()).update();
  }
  sources.outcome(source,outcome,reason);if(jdbc.sql("UPDATE settings SET synthesis_cursor=? WHERE owner=? AND synthesis_cursor=?").params(j.seq(),j.owner(),j.seq()-1).update()!=1)throw new IllegalStateException("Cursor CAS conflict");
  if(jdbc.sql("UPDATE memory_job SET state=?,outcome=?,reason=?,lease_token=NULL,lease_until=NULL,updated_at=? WHERE owner=? AND id=? AND state NOT IN('COMPLETED','FAILED')").params(outcome.equals("GAP")?"FAILED":"COMPLETED",outcome,reason,stamp(now),j.owner(),j.id()).update()!=1)throw new IllegalStateException("Terminal CAS conflict");
 }
 private long cursor(UUID owner){return jdbc.sql("SELECT synthesis_cursor FROM settings WHERE owner=?").param(owner).query(Long.class).single();}
 private void recover(UUID owner){
  var expired=jdbc.sql("SELECT id FROM memory_job WHERE owner=? AND state='RUNNING' AND lease_until<=?").params(owner,stamp(clock.instant())).query(UUID.class).list();
  for(UUID id:expired)locked(owner,()->{
   if(policies.lock(owner).isEmpty())return false;
   var days=jdbc.sql("SELECT DISTINCT day_utc FROM memory_call WHERE owner=? AND job_id=? AND state='RESERVED' ORDER BY day_utc").params(owner,id).query(LocalDate.class).list();
   for(var day:days)jdbc.sql("SELECT slots FROM memory_usage_day WHERE owner=? AND day_utc=? FOR UPDATE").params(owner,day).query(Integer.class).single();
   var job=find(owner,id);if(job==null||!job.state().equals("RUNNING")||job.lease()==null||clock.instant().isBefore(job.lease()))return false;
   for(var day:days){int count=jdbc.sql("UPDATE memory_call SET state='CONSERVATIVE',charged_bytes=10000 WHERE owner=? AND job_id=? AND day_utc=? AND state='RESERVED'").params(owner,id,day).update();jdbc.sql("UPDATE memory_usage_day SET reserved_bytes=reserved_bytes-?,charged_bytes=charged_bytes+? WHERE owner=? AND day_utc=?").params(count*10000,count*10000,owner,day).update();}
   if(job.ordinal()==0)jdbc.sql("UPDATE memory_job SET state='QUEUED',lease_token=NULL,lease_until=NULL WHERE owner=? AND id=?").params(owner,id).update();else retry(job,clock.instant());return true;
  });
 }
 private long documentVersion(UUID owner){return jdbc.sql("SELECT version FROM memory_document WHERE owner=? FOR UPDATE").param(owner).query(Long.class).optional().orElse(0L);}
 private Job find(UUID owner,UUID id){return jdbc.sql("SELECT * FROM memory_job WHERE owner=? AND id=? FOR UPDATE").params(owner,id).query(this::row).optional().orElse(null);}
 private Job row(java.sql.ResultSet r,int n)throws java.sql.SQLException{return new Job(r.getObject("id",UUID.class),r.getObject("owner",UUID.class),r.getObject("source_id",UUID.class),r.getLong("source_seq"),r.getString("state"),r.getString("phase"),instant(r,"due_at"),r.getInt("ordinal"),instant(r,"deadline_at"),r.getObject("lease_token",UUID.class),instant(r,"lease_until"),r.getLong("epoch"),r.getLong("source_revision"),r.getLong("expected_cursor"),instant(r,"observed_at"),r.getObject("message_id",UUID.class),r.getLong("document_version"));}
 private Instant instant(java.sql.ResultSet r,String name)throws java.sql.SQLException{var value=r.getTimestamp(name);return value==null?null:value.toInstant();}
 private static java.sql.Timestamp stamp(Instant i){return i==null?null:java.sql.Timestamp.from(i);}
}
