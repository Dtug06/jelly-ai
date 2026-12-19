package com.jellyai;

import java.sql.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class S103PostgresTest {
 static String url,user,password;
 static Connection db() throws SQLException{return DriverManager.getConnection(url,user,password);}
 static String scalar(String sql)throws SQLException{try(var c=db();var s=c.createStatement();var r=s.executeQuery(sql)){r.next();return r.getString(1);}}
 static java.time.Instant instant(String sql)throws SQLException{try(var c=db();var s=c.createStatement();var r=s.executeQuery(sql)){r.next();return r.getTimestamp(1).toInstant();}}
 @BeforeAll static void fixture()throws Exception{
  assertEquals(0,new ProcessBuilder("node","src/test/s1-03-fixture-check.mjs").inheritIO().start().waitFor());
  url=System.getenv("JELLY_TEST_DB_URL");user=System.getenv("JELLY_TEST_DB_USER");password=System.getenv("JELLY_TEST_DB_PASSWORD");
  Flyway.configure().dataSource(url,user,password).target("2").load().migrate();
  try(var c=db();var s=c.createStatement()){
   s.execute("INSERT INTO account VALUES ('10000000-0000-4000-8000-000000000001','fixture-owner','Synthetic owner','fixture-hash','ACTIVE')");
   s.execute("INSERT INTO settings(owner) SELECT id FROM account");
   s.execute("INSERT INTO timeline VALUES ('20000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000001',2)");
   s.execute("INSERT INTO usage_day(owner,day_utc,used_units) SELECT id,'2026-12-17',42 FROM account");
   s.execute("INSERT INTO turn(id,owner,timeline,client_id) SELECT '30000000-0000-4000-8000-000000000001',owner,id,'40000000-0000-4000-8000-000000000001' FROM timeline");
   s.execute("INSERT INTO attempt(id,owner,timeline,turn_id,ordinal,status,epoch,identity_version,identity_hash,created_at,deadline_at,finished_at,error_code,reservation_id,reservation_day,reserved_units,reservation_state,charged_units,dispatch_permitted,usage_input,usage_output) SELECT '50000000-0000-4000-8000-000000000001',owner,timeline,id,1,'FAILED',1,'jelly-canon-v1','a1cbcbfe9d321bf892925e34d0b6d4c86c209b415315fcde3772eca4cd80f5f7','2026-12-17T12:00:00Z','2026-12-17T12:02:00Z','2026-12-17T12:00:01Z','PROVIDER_UNAVAILABLE','90000000-0000-4000-8000-000000000001','2026-12-17',14000,'SETTLED_KNOWN',42,true,40,2 FROM turn");
   s.execute("INSERT INTO message(id,owner,timeline,turn_id,seq,role,content) SELECT '60000000-0000-4000-8000-000000000001',owner,timeline,id,1,'USER','I prefer diagrams before code.' FROM turn");
   s.execute("INSERT INTO evidence(id,owner,source_seq,message_id,observed_at,auto_allowed_at_ingest) SELECT '70000000-0000-4000-8000-000000000001',owner,1,id,'2026-12-17T12:00:00Z',false FROM message");
   s.execute("INSERT INTO attempt_evidence(owner,attempt_id,evidence_id,use_purpose) SELECT owner,'50000000-0000-4000-8000-000000000001',id,'CURRENT_INPUT' FROM evidence");
   s.execute("UPDATE settings SET next_source_seq=2");
  }
  Flyway.configure().dataSource(url,user,password).load().migrate();
 }
 @Test @Order(1) void preservesSeededEvidence()throws Exception{
  Flyway.configure().dataSource(url,user,password).load().migrate();
  assertEquals("1",scalar("SELECT count(*) FROM information_schema.columns WHERE table_name='settings' AND column_name='synthesis_cursor'"));
  assertEquals("false|false|0|2",scalar("SELECT auto_enabled||'|'||recall_enabled||'|'||synthesis_cursor||'|'||next_source_seq FROM settings"));
  assertEquals("1|false|1|false|PENDING",scalar("SELECT source_seq||'|'||auto_allowed_at_ingest||'|'||eligibility_revision||'|'||synthesis_excluded||'|'||processing_outcome FROM evidence"));
  assertEquals("42",scalar("SELECT used_units FROM usage_day"));
  assertEquals("FAILED|SETTLED_KNOWN|42",scalar("SELECT status||'|'||reservation_state||'|'||charged_units FROM attempt"));assertEquals("1",scalar("SELECT count(*) FROM attempt_evidence WHERE use_purpose='CURRENT_INPUT'"));
  assertEquals("I prefer diagrams before code.",scalar("SELECT content FROM message"));
 }
 @Test @Order(2) void commitsOneGroundedBlock()throws Exception{
  try(var c=db();var s=c.createStatement()){s.execute("UPDATE settings SET auto_enabled=true");s.execute("UPDATE evidence SET auto_allowed_at_ingest=true");}
  var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);
  var jdbc=org.springframework.jdbc.core.simple.JdbcClient.create(ds);
  var clock=java.time.Clock.fixed(java.time.Instant.parse("2026-12-17T12:00:01Z"),java.time.ZoneOffset.UTC);
  var fixtures=new com.jellyai.memory.SyntheticMemoryFixtures("10000000-0000-4000-8000-000000000001:70000000-0000-4000-8000-000000000001:preference");
  var engine=new com.jellyai.memory.MemoryEngine(jdbc,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(jdbc),new com.jellyai.account.OwnerFence(),fixtures,new com.jellyai.gateway.OfflineMemory("success"),clock);
  engine.tick();
  assertEquals("1",scalar("SELECT count(*) FROM memory_block"));
  assertEquals("PROCESSED|1",scalar("SELECT e.processing_outcome||'|'||s.synthesis_cursor FROM evidence e JOIN settings s ON s.owner=e.owner"));
  assertEquals("1",scalar("SELECT count(*) FROM memory_block_source"));
  assertEquals(com.jellyai.memory.MemoryPlan.CLAIM,scalar("SELECT text FROM memory_block"));
  engine.tick();assertEquals("1",scalar("SELECT count(*) FROM memory_block"));
  assertEquals("1",scalar("SELECT slots FROM memory_usage_day"));
  assertEquals("42",scalar("SELECT used_units FROM usage_day"));
 }

 @org.junit.jupiter.api.BeforeEach void reset(org.junit.jupiter.api.TestInfo info)throws Exception{
  if(info.getTestMethod().orElseThrow().getName().equals("preservesSeededEvidence"))return;
  try(var c=db();var s=c.createStatement()){
   s.execute("DELETE FROM memory_block_source; DELETE FROM memory_block; DELETE FROM memory_document; DELETE FROM memory_call; DELETE FROM memory_usage_day; DELETE FROM memory_job");
   s.execute("UPDATE turn SET selected_attempt=NULL;DELETE FROM attempt_evidence;DELETE FROM evidence WHERE id<>'70000000-0000-4000-8000-000000000001';DELETE FROM message WHERE id<>'60000000-0000-4000-8000-000000000001';DELETE FROM attempt;DELETE FROM turn WHERE id<>'30000000-0000-4000-8000-000000000001'");
   s.execute("DELETE FROM timeline WHERE owner<>'10000000-0000-4000-8000-000000000001';DELETE FROM usage_day WHERE owner<>'10000000-0000-4000-8000-000000000001';DELETE FROM settings WHERE owner<>'10000000-0000-4000-8000-000000000001';DELETE FROM account WHERE id<>'10000000-0000-4000-8000-000000000001'");
   s.execute("UPDATE settings SET auto_enabled=true,recall_enabled=false,synthesis_cursor=0,epoch=1,next_source_seq=2");
   s.execute("UPDATE evidence SET source_seq=1,state='ACTIVE',auto_allowed_at_ingest=true,eligibility_revision=1,synthesis_excluded=false,metadata_visible=true,processing_outcome='PENDING',processing_reason=NULL,observed_at='2026-12-17T12:00:00Z'");
   s.execute("UPDATE message SET content='I prefer diagrams before code.'");
   s.execute("UPDATE timeline SET next_seq=2");
  }
 }
 static final java.util.UUID OWNER=java.util.UUID.fromString("10000000-0000-4000-8000-000000000001");
 static void sql(String sql)throws Exception{try(var c=db();var s=c.createStatement()){s.execute(sql);}}
 static class MutableClock extends java.time.Clock {
  java.time.Instant now=java.time.Instant.parse("2026-12-17T12:00:01Z");
  public java.time.Instant instant(){return now;} public java.time.ZoneId getZone(){return java.time.ZoneOffset.UTC;}public java.time.Clock withZone(java.time.ZoneId zone){return this;}
  void advance(long seconds){now=now.plusSeconds(seconds);}
 }
 org.springframework.jdbc.core.simple.JdbcClient jdbc(){return org.springframework.jdbc.core.simple.JdbcClient.create(new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password));}
 com.jellyai.memory.MemoryEngine engine(java.time.Clock clock,com.jellyai.gateway.MemoryGateway gateway,String fixture){
  var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);
  return new com.jellyai.memory.MemoryEngine(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(j),new com.jellyai.account.OwnerFence(),new com.jellyai.memory.SyntheticMemoryFixtures(fixture==null?"":"10000000-0000-4000-8000-000000000001:70000000-0000-4000-8000-000000000001:"+fixture),gateway,clock);
 }
 @Test @Order(3) void rejectsUnregisteredAndMismatchedFixture()throws Exception{
  var calls=new java.util.concurrent.atomic.AtomicInteger();com.jellyai.gateway.MemoryGateway forbidden=(r,d,c)->{calls.incrementAndGet();throw new AssertionError("Denied dispatch");};
  engine(new MutableClock(),forbidden,null).tick();assertEquals("SKIP|UNREGISTERED",scalar("SELECT processing_outcome||'|'||processing_reason FROM evidence"));assertEquals(0,calls.get());
  sql("DELETE FROM memory_job; UPDATE settings SET synthesis_cursor=0; UPDATE evidence SET processing_outcome='PENDING'; UPDATE message SET content='I prefer music.'");
  engine(new MutableClock(),forbidden,"preference").tick();assertEquals("SKIP|FIXTURE_MISMATCH",scalar("SELECT processing_outcome||'|'||processing_reason FROM evidence"));assertEquals(0,calls.get());
 }
 @Test @Order(4) void checksEligibilityAtCutoff()throws Exception{
  var calls=new java.util.concurrent.atomic.AtomicInteger();com.jellyai.gateway.MemoryGateway denied=(r,d,c)->{calls.incrementAndGet();throw new AssertionError();};var clock=new MutableClock();
  sql("UPDATE settings SET auto_enabled=false");engine(clock,denied,"preference").tick();assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("0",scalar("SELECT count(*) FROM memory_job"));
  sql("UPDATE settings SET auto_enabled=true; UPDATE evidence SET auto_allowed_at_ingest=false");engine(clock,denied,"preference").tick();assertEquals("SKIP|INGEST_OFF",scalar("SELECT processing_outcome||'|'||processing_reason FROM evidence"));
  sql("DELETE FROM memory_job; UPDATE settings SET synthesis_cursor=0; UPDATE evidence SET processing_outcome='PENDING',auto_allowed_at_ingest=true,observed_at='2026-11-17T12:00:01Z'");engine(clock,denied,"preference").tick();assertEquals("GAP|EXPIRED",scalar("SELECT processing_outcome||'|'||processing_reason FROM evidence"));assertEquals(0,calls.get());
  sql("DELETE FROM memory_job; UPDATE settings SET synthesis_cursor=0; UPDATE evidence SET processing_outcome='PENDING',observed_at='2026-12-18T12:00:01Z'");engine(clock,denied,"preference").tick();assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));assertEquals(0,calls.get());
 }
 @Test @Order(5) void projectsOwnerMetadataIndependently()throws Exception{
  engine(new MutableClock(),new com.jellyai.gateway.OfflineMemory("success"),"preference").tick();
  var jobs=new com.jellyai.memory.MemoryJobs(jdbc());var id=java.util.UUID.fromString(scalar("SELECT id FROM memory_job"));
  assertEquals(1,jobs.get(OWNER,id).blockIds().size());
  for(String condition:java.util.List.of("UPDATE evidence SET observed_at='2020-01-01T00:00:00Z'","UPDATE settings SET auto_enabled=false","UPDATE settings SET recall_enabled=false")){sql("UPDATE evidence SET observed_at='2026-12-17T12:00:00Z';UPDATE settings SET auto_enabled=true,recall_enabled=true");sql(condition);assertEquals(1,jobs.get(OWNER,id).blockIds().size());}assertEquals("1",scalar("SELECT count(*) FROM memory_call"));
  sql("UPDATE evidence SET state='SUPPRESSED'");assertEquals(0,jobs.get(OWNER,id).blockIds().size());
  sql("UPDATE evidence SET state='PURGED'");assertEquals(0,jobs.get(OWNER,id).blockIds().size());
  sql("UPDATE evidence SET state='ACTIVE',metadata_visible=false");assertEquals(0,jobs.get(OWNER,id).blockIds().size());
  assertThrows(com.jellyai.conversation.ConversationFault.class,()->jobs.get(java.util.UUID.randomUUID(),id));
 }
 @Test @Order(6) void resumesQuotaWaitWithoutNewAttempt()throws Exception{
  var clock=new MutableClock();clock.now=java.time.Instant.parse("2026-12-17T23:59:50Z");sql("INSERT INTO memory_usage_day(owner,day_utc,slots) SELECT owner,'2026-12-17',16 FROM settings");
  engine(clock,new com.jellyai.gateway.OfflineMemory("success"),"preference").tick();
  assertEquals("RETRY_WAIT|BEFORE_INITIAL|0",scalar("SELECT state||'|'||phase||'|'||ordinal FROM memory_job"));assertEquals("0",scalar("SELECT count(*) FROM memory_call"));
  clock.advance(10);engine(clock,new com.jellyai.gateway.OfflineMemory("success"),"preference").tick();assertEquals("1",scalar("SELECT count(*) FROM memory_block"));
  sql("DELETE FROM memory_block_source;DELETE FROM memory_block;DELETE FROM memory_document;DELETE FROM memory_call;DELETE FROM memory_job;DELETE FROM memory_usage_day;UPDATE settings SET synthesis_cursor=0;UPDATE evidence SET processing_outcome='PENDING'");
  clock.now=java.time.Instant.parse("2026-12-17T23:59:50Z");sql("INSERT INTO memory_usage_day(owner,day_utc,slots) SELECT owner,'2026-12-17',15 FROM settings");
  engine(clock,new com.jellyai.gateway.OfflineMemory("malformed-then-valid"),"preference").tick();assertEquals("RETRY_WAIT|BEFORE_REPAIR|1",scalar("SELECT state||'|'||phase||'|'||ordinal FROM memory_job"));
  clock.advance(10);engine(clock,new com.jellyai.gateway.OfflineMemory("malformed-then-valid"),"preference").tick();assertEquals("1|2",scalar("SELECT ordinal||'|'||(SELECT count(*) FROM memory_call) FROM memory_job"));assertEquals("1",scalar("SELECT count(*) FROM memory_block"));
 }
 @Test @Order(7) void rejectsStaleReadSetAndRollsBack()throws Exception{
  var clock=new MutableClock();var mock=new com.jellyai.gateway.OfflineMemory("success");
  com.jellyai.gateway.MemoryGateway stale=(r,d,c)->{try{sql("UPDATE evidence SET eligibility_revision=eligibility_revision+1");}catch(Exception e){throw new RuntimeException(e);}return mock.synthesize(r,d,c);};
  engine(clock,stale,"preference").tick();assertEquals("0",scalar("SELECT count(*) FROM memory_block"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("1",scalar("SELECT count(*) FROM memory_call WHERE state='KNOWN'"));
 }
 @Test @Order(8) void fencesElapsedAndAbsoluteDeadline()throws Exception{
  var clock=new MutableClock();var mock=new com.jellyai.gateway.OfflineMemory("success");
  engine(clock,(r,d,c)->{var result=mock.synthesize(r,d,c);clock.advance(30);return result;},"preference").tick();assertEquals("0",scalar("SELECT count(*) FROM memory_block"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("1",scalar("SELECT count(*) FROM memory_call WHERE state='KNOWN'"));
 }
 @Test @Order(9) void recoversWithoutSkipping()throws Exception{
  var clock=new MutableClock();var worker=engine(clock,new com.jellyai.gateway.OfflineMemory("transient"),"preference");
  worker.tick();assertEquals("1",scalar("SELECT ordinal FROM memory_job"));worker.tick();assertEquals("1",scalar("SELECT ordinal FROM memory_job"));
  for(long delay:new long[]{30,120,600}){clock.advance(delay);engine(clock,new com.jellyai.gateway.OfflineMemory("transient"),"preference").tick();}
  assertEquals("4",scalar("SELECT ordinal FROM memory_job"));clock.advance(600);engine(clock,new com.jellyai.gateway.OfflineMemory("transient"),"preference").tick();assertEquals("GAP|PROCESSING_EXHAUSTED",scalar("SELECT processing_outcome||'|'||processing_reason FROM evidence"));assertEquals("1",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("4",scalar("SELECT count(*) FROM memory_call"));
 }


 @Test @Order(10) void rollsBackLineageFailureAtomically()throws Exception{
  sql("CREATE FUNCTION fixture_fail_root() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'synthetic injected root failure'; END $$; CREATE TRIGGER fixture_fail_root BEFORE INSERT ON memory_block_source FOR EACH ROW EXECUTE FUNCTION fixture_fail_root()");
  try{engine(new MutableClock(),new com.jellyai.gateway.OfflineMemory("success"),"preference").tick();assertEquals("0",scalar("SELECT count(*) FROM memory_block"));assertEquals("0",scalar("SELECT count(*) FROM memory_document"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("PENDING",scalar("SELECT processing_outcome FROM evidence"));assertEquals("RETRY_WAIT",scalar("SELECT state FROM memory_job"));}
  finally{sql("DROP TRIGGER fixture_fail_root ON memory_block_source;DROP FUNCTION fixture_fail_root()");}
 }
 @Test @Order(11) void fencesIndependentClaimersAndPolicyAfterHandoff()throws Exception{
  var entered=new java.util.concurrent.CountDownLatch(1);var release=new java.util.concurrent.CountDownLatch(1);var calls=new java.util.concurrent.atomic.AtomicInteger();var clock=new MutableClock();var mock=new com.jellyai.gateway.OfflineMemory("success");
  com.jellyai.gateway.MemoryGateway gateway=(r,d,c)->{calls.incrementAndGet();entered.countDown();try{assertTrue(release.await(10,java.util.concurrent.TimeUnit.SECONDS));}catch(InterruptedException e){throw new RuntimeException(e);}return mock.synthesize(r,d,c);};
  try(var executor=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()){
   var first=executor.submit(()->engine(clock,gateway,"preference").tick());assertTrue(entered.await(5,java.util.concurrent.TimeUnit.SECONDS));
   engine(clock,gateway,"preference").tick();assertEquals(1,calls.get());
   // This transaction completes while model wait is live: no fence or SQL lock spans it.
   sql("UPDATE settings SET epoch=epoch+1");release.countDown();first.get(10,java.util.concurrent.TimeUnit.SECONDS);
  }finally{release.countDown();}
  assertEquals("0",scalar("SELECT count(*) FROM memory_block"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("1",scalar("SELECT count(*) FROM memory_call WHERE state='KNOWN'"));
 }
 @Test @Order(12) void rejectsSameVersionStaleTokenAndLeaseEquality()throws Exception{
  var clock=new MutableClock();var mock=new com.jellyai.gateway.OfflineMemory("success");
  engine(clock,(r,d,c)->{try{sql("UPDATE memory_job SET lease_token='99999999-0000-4000-8000-000000000001'");}catch(Exception e){throw new RuntimeException(e);}return mock.synthesize(r,d,c);},"preference").tick();assertEquals("0",scalar("SELECT count(*) FROM memory_block"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));
  sql("UPDATE memory_job SET lease_until='2026-12-17T12:00:01Z'");engine(clock,mock,"preference").tick();assertEquals("RETRY_WAIT",scalar("SELECT state FROM memory_job"));assertEquals("1",scalar("SELECT ordinal FROM memory_job"));assertEquals("1",scalar("SELECT count(*) FROM memory_call"));
 }
 @Test @Order(13) void quotaRepairExpiresWithoutRepeatingInitialCall()throws Exception{
  var clock=new MutableClock();clock.now=java.time.Instant.parse("2026-12-17T23:59:50Z");sql("INSERT INTO memory_usage_day(owner,day_utc,slots) SELECT owner,'2026-12-17',15 FROM settings");engine(clock,new com.jellyai.gateway.OfflineMemory("malformed-then-valid"),"preference").tick();
  clock.advance(30);engine(clock,new com.jellyai.gateway.OfflineMemory("malformed-then-valid"),"preference").tick();assertEquals("RETRY_WAIT|BEFORE_INITIAL|1",scalar("SELECT state||'|'||phase||'|'||ordinal FROM memory_job"));assertEquals("1",scalar("SELECT count(*) FROM memory_call"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));
 }
 @Test @Order(14) void rejectsDocumentVersionChange()throws Exception{
  sql("INSERT INTO memory_document(id,owner) SELECT '80000000-0000-4000-8000-000000000001',owner FROM settings");var mock=new com.jellyai.gateway.OfflineMemory("success");
  engine(new MutableClock(),(r,d,c)->{try{sql("UPDATE memory_document SET version=version+1");}catch(Exception e){throw new RuntimeException(e);}return mock.synthesize(r,d,c);},"preference").tick();assertEquals("0",scalar("SELECT count(*) FROM memory_block"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));
 }
 @Test @Order(15) void commitsNoopAndRejectsSensitiveEvenWithSimulatedGrant()throws Exception{
  engine(new MutableClock(),new com.jellyai.gateway.OfflineMemory("noop"),"preference").tick();assertEquals("NOOP|1",scalar("SELECT e.processing_outcome||'|'||s.synthesis_cursor FROM evidence e JOIN settings s ON e.owner=s.owner"));assertEquals("0",scalar("SELECT count(*) FROM memory_document"));
  sql("DELETE FROM memory_call;DELETE FROM memory_job;DELETE FROM memory_usage_day;UPDATE settings SET synthesis_cursor=0;UPDATE evidence SET processing_outcome='PENDING'");
  engine(new MutableClock(),(r,d,c)->{throw new AssertionError("Sensitive dispatch");},"sensitive").tick();assertEquals("SKIP|CLASSIFICATION_DENIED",scalar("SELECT processing_outcome||'|'||processing_reason FROM evidence"));assertEquals("0",scalar("SELECT count(*) FROM memory_call"));
 }
 @Test @Order(16) void refusesConfirmedSequenceHole()throws Exception{
  sql("UPDATE evidence SET source_seq=2;UPDATE settings SET next_source_seq=3");engine(new MutableClock(),(r,d,c)->{throw new AssertionError("Hole dispatched");},"preference").tick();assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("0",scalar("SELECT count(*) FROM memory_call"));sql("UPDATE evidence SET source_seq=1");
 }
 @Test @Order(17) void enforcesOwnerAndRootConstraints()throws Exception{
  engine(new MutableClock(),new com.jellyai.gateway.OfflineMemory("success"),"preference").tick();
  try(var connection=db();var statement=connection.createStatement()){
   connection.setAutoCommit(false);
   var point=connection.setSavepoint();assertThrows(java.sql.SQLException.class,()->statement.execute("INSERT INTO memory_job(id,owner,source_id,source_seq,epoch,source_revision,expected_cursor,observed_at,message_id,created_at,updated_at) SELECT '90000000-0000-4000-8000-000000000001',owner,source_id,source_seq,epoch,source_revision,expected_cursor,observed_at,message_id,created_at,updated_at FROM memory_job"));connection.rollback(point);
   point=connection.setSavepoint();assertThrows(java.sql.SQLException.class,()->statement.execute("INSERT INTO memory_block_source(owner,block_id,source_id) SELECT '99999999-0000-4000-8000-000000000001',id,source_id FROM memory_block"));connection.rollback(point);
   point=connection.setSavepoint();assertThrows(java.sql.SQLException.class,()->statement.execute("UPDATE memory_usage_day SET slots=17"));connection.rollback(point);
   connection.rollback();
  }
 }

 @Test @Order(18) void startsMonotonicBudgetAtInitialReservation()throws Exception{
  var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var clock=new MutableClock();var calls=new java.util.concurrent.atomic.AtomicInteger();var mock=new com.jellyai.gateway.OfflineMemory("success");
  java.util.function.LongSupplier elapsed=()->j.sql("SELECT count(*) FROM memory_call").query(Long.class).single()==0?0:30_000_000_000L;
  var worker=new com.jellyai.memory.MemoryEngine(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(j),new com.jellyai.account.OwnerFence(),new com.jellyai.memory.SyntheticMemoryFixtures(OWNER+":70000000-0000-4000-8000-000000000001:preference"),(r,d,c)->{calls.incrementAndGet();return mock.synthesize(r,d,c);},clock,elapsed);
  worker.tick();assertEquals(0,calls.get(),"Reservation time is inside the absolute and monotonic attempt budget");assertEquals("0",scalar("SELECT count(*) FROM memory_block"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));
 }
 @Test @Order(19) void reconcilesKeyedLateResultAfterTimeoutExactlyOnce()throws Exception{
  var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var clock=new MutableClock();var nanos=new java.util.concurrent.atomic.AtomicLong();var entered=new java.util.concurrent.CountDownLatch(1);var release=new java.util.concurrent.CountDownLatch(1);var returned=new java.util.concurrent.CountDownLatch(1);var mock=new com.jellyai.gateway.OfflineMemory("success");
  com.jellyai.gateway.MemoryGateway late=(r,d,c)->{entered.countDown();boolean done=false;while(!done)try{done=release.await(5,java.util.concurrent.TimeUnit.SECONDS);}catch(InterruptedException ignored){}var result=mock.synthesize(r,d,()->false);returned.countDown();return result;};
  var worker=new com.jellyai.memory.MemoryEngine(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(j),new com.jellyai.account.OwnerFence(),new com.jellyai.memory.SyntheticMemoryFixtures(OWNER+":70000000-0000-4000-8000-000000000001:preference"),late,clock,nanos::get);
  try(var executor=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()){
   var running=executor.submit(worker::tick);assertTrue(entered.await(5,java.util.concurrent.TimeUnit.SECONDS));nanos.set(30_000_000_000L);running.get(25,java.util.concurrent.TimeUnit.SECONDS);assertEquals("CONSERVATIVE|10000",scalar("SELECT state||'|'||charged_bytes FROM memory_call"));release.countDown();assertTrue(returned.await(5,java.util.concurrent.TimeUnit.SECONDS));
   for(int i=0;i<200&&!scalar("SELECT state FROM memory_call").equals("KNOWN");i++)Thread.sleep(10);
   assertEquals("KNOWN",scalar("SELECT state FROM memory_call"),"A reliably keyed late result settles usage without publication");assertEquals("0",scalar("SELECT count(*) FROM memory_block"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));String charge=scalar("SELECT charged_bytes FROM memory_usage_day");worker.tick();assertEquals(charge,scalar("SELECT charged_bytes FROM memory_usage_day"));assertEquals("1",scalar("SELECT count(*) FROM memory_call"));
  }finally{release.countDown();}
 }
 @Test @Order(20) void rejectsMonotonicExpiryAfterWallClockRollback()throws Exception{
  var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var clock=new MutableClock();var nanos=new java.util.concurrent.atomic.AtomicLong();var mock=new com.jellyai.gateway.OfflineMemory("success");
  var worker=new com.jellyai.memory.MemoryEngine(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(j),new com.jellyai.account.OwnerFence(),new com.jellyai.memory.SyntheticMemoryFixtures(OWNER+":70000000-0000-4000-8000-000000000001:preference"),(r,d,c)->{var result=mock.synthesize(r,d,c);clock.advance(29);clock.advance(-1);nanos.set(30_000_000_000L);return result;},clock,nanos::get);
  worker.tick();assertEquals("0",scalar("SELECT count(*) FROM memory_block"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("KNOWN",scalar("SELECT state FROM memory_call"));
 }
 @Test @Order(21) void rejectsLeaseExpiryWithAbsoluteTimeRemaining()throws Exception{
  var clock=new MutableClock();var mock=new com.jellyai.gateway.OfflineMemory("success");
  engine(clock,(r,d,c)->{try{sql("UPDATE memory_job SET lease_until='2026-12-17T12:00:01Z'");}catch(Exception e){throw new RuntimeException(e);}return mock.synthesize(r,d,c);},"preference").tick();
  assertEquals("0",scalar("SELECT count(*) FROM memory_block"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("KNOWN",scalar("SELECT state FROM memory_call"));
 }
 @Test @Order(22) void delayedRepairCannotExtendOriginalDeadline()throws Exception{
  var clock=new MutableClock();var count=new java.util.concurrent.atomic.AtomicInteger();var mock=new com.jellyai.gateway.OfflineMemory("success");
  engine(clock,(r,d,c)->{int call=count.incrementAndGet();if(call==1){clock.advance(29);return new com.jellyai.gateway.ModelGateway.Result(com.jellyai.gateway.ModelGateway.Kind.COMPLETE,"{",null,new com.jellyai.gateway.ModelGateway.Usage(com.jellyai.gateway.ModelGateway.UsageKind.KNOWN,r.inputBytes(),1));}var result=mock.synthesize(r,d,c);clock.advance(1);return result;},"preference").tick();
  assertEquals(2,count.get());assertEquals("1",scalar("SELECT ordinal FROM memory_job"));assertEquals(java.time.Instant.parse("2026-12-17T12:00:31Z"),instant("SELECT deadline_at FROM memory_job"));assertEquals("0",scalar("SELECT count(*) FROM memory_block"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("2",scalar("SELECT count(*) FROM memory_call WHERE state='KNOWN'"));
 }
 @Test @Order(23) void policyFenceBeforeHandoffProvesZeroCallsAndRelease()throws Exception{
  var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var checks=new java.util.concurrent.atomic.AtomicInteger();var calls=new java.util.concurrent.atomic.AtomicInteger();var clock=new MutableClock();
  var policy=new com.jellyai.account.OwnerPolicies(j){@Override public java.util.Optional<Policy> lock(java.util.UUID owner){if(checks.incrementAndGet()==3)j.sql("UPDATE settings SET epoch=epoch+1 WHERE owner=?").param(owner).update();return super.lock(owner);}};
  var worker=new com.jellyai.memory.MemoryEngine(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),policy,new com.jellyai.account.OwnerFence(),new com.jellyai.memory.SyntheticMemoryFixtures(OWNER+":70000000-0000-4000-8000-000000000001:preference"),(r,d,c)->{calls.incrementAndGet();throw new AssertionError("Stale pre-handoff call");},clock);
  worker.tick();assertEquals(0,calls.get());assertEquals("RELEASED|0",scalar("SELECT state||'|'||charged_bytes FROM memory_call"));assertEquals("0|0|0",scalar("SELECT slots||'|'||reserved_bytes||'|'||charged_bytes FROM memory_usage_day"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));
 }
 @Test @Order(24) void missingRootsAndLostOwnerPermissionHideMetadata()throws Exception{
  engine(new MutableClock(),new com.jellyai.gateway.OfflineMemory("success"),"preference").tick();var jobs=new com.jellyai.memory.MemoryJobs(jdbc());var id=java.util.UUID.fromString(scalar("SELECT id FROM memory_job"));
  sql("DELETE FROM memory_block_source");assertEquals(0,jobs.get(OWNER,id).blockIds().size());sql("UPDATE account SET status='DISABLED'");try{assertThrows(com.jellyai.conversation.ConversationFault.class,()->jobs.get(OWNER,id));}finally{sql("UPDATE account SET status='ACTIVE'");}
 }
 java.util.UUID appendSource(int seq,String text,java.time.Instant observed,boolean ingest)throws Exception{
  var turn=java.util.UUID.randomUUID();var message=java.util.UUID.randomUUID();var source=java.util.UUID.randomUUID();var j=jdbc();
  j.sql("INSERT INTO turn(id,owner,timeline,client_id) VALUES (?,?,'20000000-0000-4000-8000-000000000001',?)").params(turn,OWNER,java.util.UUID.randomUUID()).update();
  j.sql("INSERT INTO message(id,owner,timeline,turn_id,seq,role,content,created_at) VALUES (?,?,'20000000-0000-4000-8000-000000000001',?,?,'USER',?,?)").params(message,OWNER,turn,seq,text,java.sql.Timestamp.from(observed)).update();
  j.sql("INSERT INTO evidence(id,owner,source_seq,message_id,observed_at,auto_allowed_at_ingest) VALUES (?,?,?,?,?,?)").params(source,OWNER,seq,message,java.sql.Timestamp.from(observed),ingest).update();j.sql("UPDATE settings SET next_source_seq=greatest(next_source_seq,?) WHERE owner=?").params(seq+1,OWNER).update();return source;
 }
 com.jellyai.memory.MemoryEngine bindingsEngine(java.time.Clock clock,com.jellyai.gateway.MemoryGateway gateway,String bindings){
  var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);return new com.jellyai.memory.MemoryEngine(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(j),new com.jellyai.account.OwnerFence(),new com.jellyai.memory.SyntheticMemoryFixtures(bindings),gateway,clock);
 }
 @Test @Order(25) void advancesFiveThroughSevenOnlyWithExplicitOutcomes()throws Exception{
  var clock=new MutableClock();sql("UPDATE evidence SET source_seq=5,auto_allowed_at_ingest=false;UPDATE settings SET synthesis_cursor=4,next_source_seq=6");var six=appendSource(6,"I prefer diagrams before code.",clock.now,true);var seven=appendSource(7,"I prefer diagrams before code.",clock.now.plusSeconds(86400),true);String bindings=OWNER+":70000000-0000-4000-8000-000000000001:preference,"+OWNER+":"+six+":preference,"+OWNER+":"+seven+":preference";
  bindingsEngine(clock,new com.jellyai.gateway.OfflineMemory("success"),bindings).tick();assertEquals("5",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("SKIP",scalar("SELECT processing_outcome FROM evidence WHERE source_seq=5"));
  bindingsEngine(clock,new com.jellyai.gateway.OfflineMemory("transient"),bindings).tick();bindingsEngine(clock,new com.jellyai.gateway.OfflineMemory("success"),bindings).tick();assertEquals("5",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("0",scalar("SELECT count(*) FROM memory_job WHERE source_seq=7"));
  clock.advance(30L*86400+1);bindingsEngine(clock,new com.jellyai.gateway.OfflineMemory("success"),bindings).tick();assertEquals("6",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("GAP",scalar("SELECT processing_outcome FROM evidence WHERE source_seq=6"));bindingsEngine(clock,new com.jellyai.gateway.OfflineMemory("success"),bindings).tick();assertEquals("7",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("1",scalar("SELECT count(*) FROM memory_block"));assertEquals(seven.toString(),scalar("SELECT source_id FROM memory_block_source"));
 }
 @Test @Order(26) void correctionCreatesOnlyItsDatedRootWithoutRewritingPriorBlock()throws Exception{
  var clock=new MutableClock();engine(clock,new com.jellyai.gateway.OfflineMemory("success"),"preference").tick();String old=scalar("SELECT id||'|'||text||'|'||observed_at||'|'||version FROM memory_block");clock.advance(60);var correction=appendSource(2,"Correction: I prefer diagrams before code.",clock.now,true);sql("UPDATE evidence SET synthesis_excluded=true,eligibility_revision=eligibility_revision+1 WHERE source_seq=1;UPDATE settings SET epoch=epoch+1");
  bindingsEngine(clock,new com.jellyai.gateway.OfflineMemory("success"),OWNER+":"+correction+":correction").tick();assertEquals("2",scalar("SELECT count(*) FROM memory_block"));assertEquals(old,scalar("SELECT id||'|'||text||'|'||observed_at||'|'||version FROM memory_block WHERE source_id='70000000-0000-4000-8000-000000000001'"));assertEquals("1",scalar("SELECT count(*) FROM memory_block_source WHERE source_id='"+correction+"'"));assertEquals(java.time.Instant.parse("2026-12-17T12:01:01Z"),instant("SELECT observed_at FROM memory_block WHERE source_id='"+correction+"'"));
 }
 @Test @Order(27) void enforcesJobSourceSequenceIdentity()throws Exception{
  engine(new MutableClock(),new com.jellyai.gateway.OfflineMemory("success"),"preference").tick();
  try(var c=db();var s=c.createStatement()){c.setAutoCommit(false);var failure=assertThrows(SQLException.class,()->s.execute("UPDATE memory_job SET source_seq=9"),"Durable job sequence must match its actual Evidence identity");assertEquals("23503",failure.getSQLState());c.rollback();}
 }
 @Test @Order(28) void enforcesJobMessageIdentity()throws Exception{
  engine(new MutableClock(),new com.jellyai.gateway.OfflineMemory("success"),"preference").tick();var other=appendSource(2,"I prefer diagrams before code.",new MutableClock().now,true);
  try(var c=db();var s=c.createStatement()){c.setAutoCommit(false);var failure=assertThrows(SQLException.class,()->s.execute("UPDATE memory_job SET message_id=(SELECT message_id FROM evidence WHERE id='"+other+"')"),"Durable job message must belong to its exact Evidence source");assertEquals("23503",failure.getSQLState());c.rollback();}
 }
 @Test @Order(29) void restartHonorsLiveLeaseThenReconcilesUnknownReservation()throws Exception{
  var clock=new MutableClock();engine(clock,new com.jellyai.gateway.OfflineMemory("transient"),"preference").tick();
  sql("UPDATE memory_job SET state='RUNNING',phase='BEFORE_INITIAL',lease_token='99999999-0000-4000-8000-000000000002',lease_until='2026-12-17T12:01:31Z';UPDATE memory_call SET state='RESERVED',charged_bytes=0,output_bytes=NULL;UPDATE memory_usage_day SET reserved_bytes=10000,charged_bytes=0");
  engine(clock,(r,d,c)->{throw new AssertionError("Live lease takeover");},"preference").tick();assertEquals("RUNNING|1",scalar("SELECT state||'|'||ordinal FROM memory_job"));assertEquals("1",scalar("SELECT count(*) FROM memory_call"));
  clock.advance(90);engine(clock,new com.jellyai.gateway.OfflineMemory("success"),"preference").tick();assertEquals("RETRY_WAIT|1",scalar("SELECT state||'|'||ordinal FROM memory_job"));assertEquals("CONSERVATIVE|10000",scalar("SELECT state||'|'||charged_bytes FROM memory_call"));assertEquals("0|10000",scalar("SELECT reserved_bytes||'|'||charged_bytes FROM memory_usage_day"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));
  clock.advance(30);engine(clock,new com.jellyai.gateway.OfflineMemory("success"),"preference").tick();assertEquals("COMPLETED|2",scalar("SELECT state||'|'||ordinal FROM memory_job"));assertEquals("1",scalar("SELECT count(*) FROM memory_block"));assertEquals("2",scalar("SELECT count(*) FROM memory_call"));assertEquals("0",scalar("SELECT reserved_bytes FROM memory_usage_day"));
 }
 @Test @Order(30) void reconcilesCommittedSuccessAfterAmbiguousCommit()throws Exception{
  var delegate=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);var injected=new java.util.concurrent.atomic.AtomicBoolean();
  var ds=new org.springframework.jdbc.datasource.AbstractDataSource(){@Override public Connection getConnection(String username,String password)throws SQLException{return getConnection();}@Override public Connection getConnection()throws SQLException{
   var connection=delegate.getConnection();return (Connection)java.lang.reflect.Proxy.newProxyInstance(Connection.class.getClassLoader(),new Class<?>[]{Connection.class},(proxy,method,args)->{
    if(method.getName().equals("commit")&&!injected.get()){
     boolean hasBlock;try(var s=connection.createStatement();var r=s.executeQuery("SELECT count(*) FROM memory_block")){r.next();hasBlock=r.getInt(1)>0;}
     if(hasBlock&&injected.compareAndSet(false,true)){connection.commit();throw new SQLException("Synthetic unknown commit response","08006");}
    }
    try{return method.invoke(connection,args);}catch(java.lang.reflect.InvocationTargetException failure){throw failure.getCause();}
   });
  }};
  var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var clock=new MutableClock();var worker=new com.jellyai.memory.MemoryEngine(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(j),new com.jellyai.account.OwnerFence(),new com.jellyai.memory.SyntheticMemoryFixtures(OWNER+":70000000-0000-4000-8000-000000000001:preference"),new com.jellyai.gateway.OfflineMemory("success"),clock);
  worker.tick();assertTrue(injected.get());assertEquals(0,retainedTimers(worker),"Durable committed outcome must reclaim timer even when commit response was lost");assertEquals("COMPLETED|PROCESSED",scalar("SELECT state||'|'||outcome FROM memory_job"));worker.tick();assertEquals("1",scalar("SELECT count(*) FROM memory_block"));assertEquals("1",scalar("SELECT count(*) FROM memory_call"));assertEquals("1",scalar("SELECT synthesis_cursor FROM settings"));
 }
 @Test @Order(31) void boundsFourAttemptsToEightConservativeSlots()throws Exception{
  var clock=new MutableClock();com.jellyai.gateway.MemoryGateway invalid=(r,d,c)->new com.jellyai.gateway.ModelGateway.Result(com.jellyai.gateway.ModelGateway.Kind.COMPLETE,"{",null,com.jellyai.gateway.ModelGateway.Usage.unknown());
  engine(clock,invalid,"preference").tick();for(long delay:new long[]{30,120,600}){clock.advance(delay);engine(clock,invalid,"preference").tick();}clock.advance(600);engine(clock,invalid,"preference").tick();
  assertEquals("8|80000|0",scalar("SELECT slots||'|'||charged_bytes||'|'||reserved_bytes FROM memory_usage_day"));assertEquals("8",scalar("SELECT count(*) FROM memory_call"));assertEquals("4|GAP",scalar("SELECT ordinal||'|'||outcome FROM memory_job"));assertEquals("0",scalar("SELECT count(*) FROM memory_block"));
 }
 javax.sql.DataSource bodyTrackingDataSource(java.util.concurrent.atomic.AtomicInteger reads){
  return bodyTrackingDataSource(reads,null,()->{});
 }
 javax.sql.DataSource bodyTrackingDataSource(java.util.concurrent.atomic.AtomicInteger reads,String state,Runnable elapsed){
  var delegate=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);
  var advanced=new java.util.concurrent.atomic.AtomicBoolean();
  return new org.springframework.jdbc.datasource.AbstractDataSource(){@Override public Connection getConnection(String username,String password)throws SQLException{return getConnection();}@Override public Connection getConnection()throws SQLException{
   var connection=delegate.getConnection();return (Connection)java.lang.reflect.Proxy.newProxyInstance(Connection.class.getClassLoader(),new Class<?>[]{Connection.class},(proxy,method,args)->{
    if(method.getName().equals("prepareStatement")&&args!=null&&args[0] instanceof String sql&&sql.startsWith("SELECT content FROM message")){
     reads.incrementAndGet();if(state!=null&&!advanced.get())try(var s=connection.createStatement();var r=s.executeQuery("SELECT count(*) FROM memory_call WHERE state='"+state+"'")){r.next();if(r.getInt(1)>0&&advanced.compareAndSet(false,true))elapsed.run();}
    }
    try{return method.invoke(connection,args);}catch(java.lang.reflect.InvocationTargetException failure){throw failure.getCause();}
   });
  }};
 }
 @Test @Order(32) void expiredRepairDeadlineDoesNotReconstituteInput()throws Exception{
  var reads=new java.util.concurrent.atomic.AtomicInteger();var ds=bodyTrackingDataSource(reads);var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var clock=new MutableClock();clock.now=java.time.Instant.parse("2026-12-17T23:59:50Z");sql("INSERT INTO memory_usage_day(owner,day_utc,slots) SELECT owner,'2026-12-17',15 FROM settings");
  var worker=new com.jellyai.memory.MemoryEngine(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(j),new com.jellyai.account.OwnerFence(),new com.jellyai.memory.SyntheticMemoryFixtures(OWNER+":70000000-0000-4000-8000-000000000001:preference"),new com.jellyai.gateway.OfflineMemory("malformed-then-valid"),clock);
  worker.tick();int authorizedReads=reads.get();assertTrue(authorizedReads>0);clock.advance(30);worker.tick();assertEquals(authorizedReads,reads.get(),"Deadline guards precede reconstruction of the approved input");assertEquals("1",scalar("SELECT count(*) FROM memory_call"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));
 }
 @Test @Order(33) void exhaustionClosesWithoutWaitingForBackoffOrQuotaReset()throws Exception{
  var clock=new MutableClock();sql("INSERT INTO memory_usage_day(owner,day_utc,slots) SELECT owner,'2026-12-17',8 FROM settings");com.jellyai.gateway.MemoryGateway invalid=(r,d,c)->new com.jellyai.gateway.ModelGateway.Result(com.jellyai.gateway.ModelGateway.Kind.COMPLETE,"{",null,com.jellyai.gateway.ModelGateway.Usage.unknown());
  engine(clock,invalid,"preference").tick();for(long delay:new long[]{30,120,600}){clock.advance(delay);engine(clock,invalid,"preference").tick();}
  assertEquals("16",scalar("SELECT slots FROM memory_usage_day"));engine(clock,(r,d,c)->{throw new AssertionError("Exhausted ordinal cannot dispatch");},"preference").tick();assertEquals("FAILED|GAP",scalar("SELECT state||'|'||outcome FROM memory_job"),"Fresh terminal failure is quota-independent and needs no fifth-attempt backoff");assertEquals("1",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("8",scalar("SELECT count(*) FROM memory_call"));
 }
 @Test @Order(34) void neverReadsExpiredSourceBody()throws Exception{
  var reads=new java.util.concurrent.atomic.AtomicInteger();var ds=bodyTrackingDataSource(reads);var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var clock=new MutableClock();sql("UPDATE evidence SET observed_at='2026-11-17T12:00:01Z'");
  var worker=new com.jellyai.memory.MemoryEngine(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(j),new com.jellyai.account.OwnerFence(),new com.jellyai.memory.SyntheticMemoryFixtures(OWNER+":70000000-0000-4000-8000-000000000001:preference"),(r,d,c)->{throw new AssertionError("Expired source dispatch");},clock);worker.tick();assertEquals(0,reads.get());assertEquals("GAP|EXPIRED",scalar("SELECT processing_outcome||'|'||processing_reason FROM evidence"));
 }
 @org.junit.jupiter.api.io.TempDir java.nio.file.Path correctiveDirectory;
 // Inspect retained scheduling state, not a public product projection.
 int retainedTimers(com.jellyai.memory.MemoryEngine worker)throws Exception{
  var field=com.jellyai.memory.MemoryEngine.class.getDeclaredField("timers");field.setAccessible(true);return ((java.util.Map<?,?>)field.get(worker)).size();
 }
 @Test @Order(44) void releasesTimersAfterSuccessAndEachRetry(org.junit.jupiter.api.TestInfo info)throws Exception{
  var clock=new MutableClock();var worker=engine(clock,new com.jellyai.gateway.OfflineMemory("transient"),"preference");
  for(long delay:new long[]{0,30,120,600}){clock.advance(delay);worker.tick();assertEquals(0,retainedTimers(worker),"A durably closed retry ordinal must not accumulate timers");}
  worker.tick();assertEquals("FAILED",scalar("SELECT state FROM memory_job"));assertEquals(0,retainedTimers(worker));
  reset(info);worker=engine(clock,new com.jellyai.gateway.OfflineMemory("success"),"preference");worker.tick();assertEquals("COMPLETED",scalar("SELECT state FROM memory_job"));assertEquals(0,retainedTimers(worker));
 }
 @Test @Order(45) void retainsLiveRepairTimerAcrossQuotaAndWallRollbackThenReleases()throws Exception{
  var clock=new MutableClock();clock.now=java.time.Instant.parse("2026-12-17T23:59:50Z");var nanos=new java.util.concurrent.atomic.AtomicLong();var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var calls=new java.util.concurrent.atomic.AtomicInteger();
  sql("INSERT INTO memory_usage_day(owner,day_utc,slots) SELECT owner,'2026-12-17',15 FROM settings");
  var worker=new com.jellyai.memory.MemoryEngine(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(j),new com.jellyai.account.OwnerFence(),new com.jellyai.memory.SyntheticMemoryFixtures(OWNER+":70000000-0000-4000-8000-000000000001:preference"),(r,d,c)->{calls.incrementAndGet();return new com.jellyai.gateway.ModelGateway.Result(com.jellyai.gateway.ModelGateway.Kind.COMPLETE,"{",null,com.jellyai.gateway.ModelGateway.Usage.unknown());},clock,nanos::get);
  worker.tick();assertEquals("RETRY_WAIT|BEFORE_REPAIR|1",scalar("SELECT state||'|'||phase||'|'||ordinal FROM memory_job"));assertEquals(1,retainedTimers(worker));
  clock.advance(10);clock.advance(-1);nanos.set(30_000_000_000L);worker.tick();assertEquals(1,retainedTimers(worker),"Before due, same ordinal keeps its monotonic timer");
  clock.advance(1);worker.tick();assertEquals("RETRY_WAIT|BEFORE_INITIAL|1",scalar("SELECT state||'|'||phase||'|'||ordinal FROM memory_job"));assertEquals(1,calls.get(),"No repair may revive an elapsed ordinal after wall rollback");assertEquals(0,retainedTimers(worker));
 }
 @Test @Order(46) void releasesTimerAfterExpiredLeaseRecovery()throws Exception{
  var clock=new MutableClock();var worker=engine(clock,(r,d,c)->{try{sql("UPDATE memory_job SET lease_token='99999999-0000-4000-8000-000000000001'");}catch(Exception e){throw new RuntimeException(e);}return new com.jellyai.gateway.OfflineMemory("success").synthesize(r,d,c);},"preference");
  worker.tick();assertEquals(1,retainedTimers(worker),"A live same ordinal is retained when another token owns the durable lease");clock.advance(90);worker.tick();assertEquals("RETRY_WAIT",scalar("SELECT state FROM memory_job"));assertEquals(0,retainedTimers(worker));
 }

 @Test @Order(47) void timerCleanupFollowsDurabilityAcrossRollbackAndUnknownRetryCommit(org.junit.jupiter.api.TestInfo info)throws Exception{
  for(String mode:java.util.List.of("reservation-rollback","retry-rollback","retry-unknown")){
   reset(info);var delegate=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);var injected=new java.util.concurrent.atomic.AtomicBoolean();
   var ds=new org.springframework.jdbc.datasource.AbstractDataSource(){@Override public Connection getConnection(String username,String password)throws SQLException{return getConnection();}@Override public Connection getConnection()throws SQLException{
    var connection=delegate.getConnection();return (Connection)java.lang.reflect.Proxy.newProxyInstance(Connection.class.getClassLoader(),new Class<?>[]{Connection.class},(proxy,method,args)->{
     if(method.getName().equals("commit")&&!injected.get()){
      boolean target;try(var statement=connection.createStatement();var result=statement.executeQuery("SELECT count(*) FROM memory_job WHERE ordinal=1 AND state='"+(mode.equals("reservation-rollback")?"RUNNING":"RETRY_WAIT")+"'")){result.next();target=result.getInt(1)>0;}
      if(target&&injected.compareAndSet(false,true)){if(mode.equals("retry-unknown"))connection.commit();else connection.rollback();throw new SQLException("Synthetic commit response failure","08006");}
     }
     try{return method.invoke(connection,args);}catch(java.lang.reflect.InvocationTargetException failure){throw failure.getCause();}
    });
   }};
   var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var clock=new MutableClock();var worker=new com.jellyai.memory.MemoryEngine(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(j),new com.jellyai.account.OwnerFence(),new com.jellyai.memory.SyntheticMemoryFixtures(OWNER+":70000000-0000-4000-8000-000000000001:preference"),new com.jellyai.gateway.OfflineMemory("transient"),clock);
   assertThrows(RuntimeException.class,worker::tick);assertTrue(injected.get());
   if(mode.equals("retry-rollback")){assertEquals("RUNNING|1",scalar("SELECT state||'|'||ordinal FROM memory_job"));assertEquals(1,retainedTimers(worker),"Rolled-back close must preserve the live ordinal timer");}
   else assertEquals(0,retainedTimers(worker),"Uncommitted reservation or durably closed retry must release its timer: "+mode);
   clock.advance(90);worker.tick();assertEquals(0,retainedTimers(worker));
  }
 }

 @Test @Order(48) void quoteOracleRejectsMalformedForeignFixtureClaimWithoutRepair()throws Exception{
  sql("UPDATE message SET content='A fictional character says: I prefer diagrams before code.'");var calls=new java.util.concurrent.atomic.AtomicInteger();
  var worker=engine(new MutableClock(),(r,d,c)->{calls.incrementAndGet();assertNull(r.repairReason());return new com.jellyai.gateway.ModelGateway.Result(com.jellyai.gateway.ModelGateway.Kind.COMPLETE,com.jellyai.memory.MemoryPlan.VALID.replace("\"op\":\"UPSERT_BLOCK\",",""),null,com.jellyai.gateway.ModelGateway.Usage.unknown());},"quote");
  worker.tick();assertEquals(1,calls.get(),"Unsupported identifiable claim is not eligible for a schema repair call");assertEquals("1",scalar("SELECT count(*) FROM memory_call"));assertEquals("RETRY_WAIT|BEFORE_INITIAL",scalar("SELECT state||'|'||phase FROM memory_job"));assertEquals("0",scalar("SELECT count(*) FROM memory_block"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));assertEquals(0,retainedTimers(worker));
 }
 @Test @Order(99) void rehearsesAdditiveCorrectiveMigrationOnDisposableFixture()throws Exception{
  String before=scalar("SELECT e.id||'|'||e.source_seq||'|'||e.message_id||'|'||u.used_units FROM evidence e JOIN usage_day u ON u.owner=e.owner");
  String next=scalar("SELECT (max(version::int)+1)::text FROM flyway_schema_history WHERE success");
  java.nio.file.Files.writeString(correctiveDirectory.resolve("V"+next+"__fixture_additive_repair.sql"),"ALTER TABLE memory_job ADD COLUMN fixture_rehearsal smallint NOT NULL DEFAULT 0 CHECK(fixture_rehearsal>=0);\n");
  Flyway.configure().dataSource(url,user,password).locations("classpath:db/migration","filesystem:"+correctiveDirectory.toAbsolutePath()).load().migrate();assertEquals(next,scalar("SELECT max(version::int) FROM flyway_schema_history WHERE success"));assertEquals(before,scalar("SELECT e.id||'|'||e.source_seq||'|'||e.message_id||'|'||u.used_units FROM evidence e JOIN usage_day u ON u.owner=e.owner"));assertEquals("1",scalar("SELECT count(*) FROM information_schema.columns WHERE table_name='memory_job' AND column_name='fixture_rehearsal'"));
 }
 @Test @Order(35) void rechecksAbsoluteDeadlineAfterSqlBeforeHandoff()throws Exception{
  var clock=new MutableClock();var reads=new java.util.concurrent.atomic.AtomicInteger();var ds=bodyTrackingDataSource(reads,"RESERVED",()->clock.advance(30));var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var calls=new java.util.concurrent.atomic.AtomicInteger();var mock=new com.jellyai.gateway.OfflineMemory("success");
  var worker=new com.jellyai.memory.MemoryEngine(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(j),new com.jellyai.account.OwnerFence(),new com.jellyai.memory.SyntheticMemoryFixtures(OWNER+":70000000-0000-4000-8000-000000000001:preference"),(r,d,c)->{calls.incrementAndGet();return mock.synthesize(r,d,()->false);},clock);
  worker.tick();assertEquals(0,calls.get(),"A deadline reached while checking SQL cannot authorize handoff");assertEquals("RELEASED",scalar("SELECT state FROM memory_call"));assertEquals("0",scalar("SELECT count(*) FROM memory_block"));
 }
 @Test @Order(36) void rechecksSourceCutoffAtAtomicApplyBoundary()throws Exception{
  var clock=new MutableClock();sql("UPDATE evidence SET observed_at='2026-11-17T12:00:02Z'");var reads=new java.util.concurrent.atomic.AtomicInteger();var ds=bodyTrackingDataSource(reads,"KNOWN",()->clock.advance(1));var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);
  var worker=new com.jellyai.memory.MemoryEngine(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(j),new com.jellyai.account.OwnerFence(),new com.jellyai.memory.SyntheticMemoryFixtures(OWNER+":70000000-0000-4000-8000-000000000001:preference"),new com.jellyai.gateway.OfflineMemory("success"),clock);
  worker.tick();assertEquals("0",scalar("SELECT count(*) FROM memory_block"),"Source aging during apply validation discards the proposal");assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));clock.advance(30);worker.tick();assertEquals("GAP|EXPIRED",scalar("SELECT processing_outcome||'|'||processing_reason FROM evidence"));assertEquals("1",scalar("SELECT count(*) FROM memory_call"));
 }
 @Test @Order(37) void ownerListIsBoundedNewestFirstAndStateFiltered()throws Exception{
  var clock=new MutableClock();sql("UPDATE evidence SET auto_allowed_at_ingest=false");engine(clock,(r,d,c)->{throw new AssertionError();},null).tick();for(int seq=2;seq<=22;seq++){clock.advance(1);appendSource(seq,"I prefer diagrams before code.",clock.now,false);engine(clock,(r,d,c)->{throw new AssertionError();},null).tick();}
  var jobs=new com.jellyai.memory.MemoryJobs(jdbc());var list=jobs.list(OWNER,null);assertEquals(20,list.size());assertEquals(scalar("SELECT id FROM memory_job WHERE source_seq=22"),list.get(0).jobId().toString());assertEquals(scalar("SELECT id FROM memory_job WHERE source_seq=3"),list.get(19).jobId().toString());assertEquals(20,jobs.list(OWNER,"COMPLETED").size());assertTrue(jobs.list(OWNER,"FAILED").isEmpty());assertThrows(IllegalArgumentException.class,()->jobs.list(OWNER,"completed"));assertTrue(jobs.list(java.util.UUID.randomUUID(),null).isEmpty());
 }
 @Test @Order(38) void sharedFencePolicyTransactionWinsWhileModelWaits()throws Exception{
  var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var manager=new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds);var policies=new com.jellyai.account.OwnerPolicies(j);var fence=new com.jellyai.account.OwnerFence();var entered=new java.util.concurrent.CountDownLatch(1);var release=new java.util.concurrent.CountDownLatch(1);var clock=new MutableClock();var mock=new com.jellyai.gateway.OfflineMemory("success");
  var worker=new com.jellyai.memory.MemoryEngine(j,manager,policies,fence,new com.jellyai.memory.SyntheticMemoryFixtures(OWNER+":70000000-0000-4000-8000-000000000001:preference"),(r,d,c)->{entered.countDown();try{release.await(5,java.util.concurrent.TimeUnit.SECONDS);}catch(InterruptedException e){throw new RuntimeException(e);}return mock.synthesize(r,d,c);},clock);
  try(var executor=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()){
   var running=executor.submit(worker::tick);try{assertTrue(entered.await(3,java.util.concurrent.TimeUnit.SECONDS));fence.withOwner(OWNER,()->new org.springframework.transaction.support.TransactionTemplate(manager).execute(status->{policies.lock(OWNER).orElseThrow();j.sql("UPDATE settings SET epoch=epoch+1,auto_enabled=false WHERE owner=?").param(OWNER).update();return true;}));}finally{release.countDown();}running.get(5,java.util.concurrent.TimeUnit.SECONDS);
  }
  assertEquals("0",scalar("SELECT count(*) FROM memory_block"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("KNOWN",scalar("SELECT state FROM memory_call"));
 }
 @Test @Order(39) void defersAppendBeyondCapturedCommittedHighWater()throws Exception{
  var clock=new MutableClock();engine(clock,new com.jellyai.gateway.OfflineMemory("success"),"preference").tick();var registration=correctiveDirectory.resolve("bindings.txt");java.nio.file.Files.writeString(registration,"");
  var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var appended=new java.util.concurrent.atomic.AtomicBoolean();var newSource=new java.util.concurrent.atomic.AtomicReference<java.util.UUID>();var calls=new java.util.concurrent.atomic.AtomicInteger();
  var policy=new com.jellyai.account.OwnerPolicies(j){@Override public java.util.Optional<Policy> lock(java.util.UUID owner){
   if(appended.compareAndSet(false,true))try{
    var appendDs=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);var appendJdbc=org.springframework.jdbc.core.simple.JdbcClient.create(appendDs);var appendPolicies=new com.jellyai.account.OwnerPolicies(appendJdbc);var evidence=new com.jellyai.evidence.UserEvidence(appendJdbc,appendPolicies);
    var store=new com.jellyai.conversation.ConversationStore(appendJdbc,new org.springframework.jdbc.datasource.DataSourceTransactionManager(appendDs),appendPolicies,evidence,new com.jellyai.context.SyntheticContext(clock),clock);
    // Model the independent sender on a separate thread so it has no ambient worker transaction.
    var sending=new java.util.concurrent.FutureTask<>(()->store.accept(owner,java.util.UUID.randomUUID(),"I prefer diagrams before code.").receipt());
    Thread.startVirtualThread(sending);
    var receipt=sending.get(10,java.util.concurrent.TimeUnit.SECONDS);var id=evidence.chatSource(owner,receipt.userMessageId()).orElseThrow().id();newSource.set(id);java.nio.file.Files.writeString(registration,owner+":"+id+":preference");
   }catch(Exception failure){throw new RuntimeException(failure);}return super.lock(owner);
  }};
  var mock=new com.jellyai.gateway.OfflineMemory("success");var worker=new com.jellyai.memory.MemoryEngine(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),policy,new com.jellyai.account.OwnerFence(),new com.jellyai.memory.SyntheticMemoryFixtures("@"+registration.toAbsolutePath()),(r,d,c)->{calls.incrementAndGet();return mock.synthesize(r,d,c);},clock);
  worker.tick();assertNotNull(newSource.get());assertEquals(0,calls.get(),"A committed append beyond captured H waits for the next scan");assertEquals("1",scalar("SELECT synthesis_cursor FROM settings"));worker.tick();assertEquals(1,calls.get());assertEquals("2",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("QUEUED",scalar("SELECT status FROM attempt"));
 }
 @Test @Order(40) void rejectsDuplicateOriginAndMissingRootAtCommit()throws Exception{
  var clock=new MutableClock();engine(clock,new com.jellyai.gateway.OfflineMemory("success"),"preference").tick();var second=appendSource(2,"I prefer diagrams before code.",clock.now,true);
  try(var c=db();var s=c.createStatement()){
   c.setAutoCommit(false);var point=c.setSavepoint();assertEquals("23505",assertThrows(SQLException.class,()->s.execute("INSERT INTO memory_block(id,owner,document_id,job_id,source_id,text,observed_at,created_at) SELECT '88888888-0000-4000-8000-000000000001',owner,document_id,job_id,source_id,text,observed_at,created_at FROM memory_block")).getSQLState());c.rollback(point);
   s.execute("INSERT INTO memory_job(id,owner,source_id,source_seq,state,outcome,ordinal,deadline_at,epoch,source_revision,expected_cursor,observed_at,message_id,document_version,created_at,updated_at) SELECT '99999999-0000-4000-8000-000000000003',owner,id,source_seq,'COMPLETED','PROCESSED',1,'2026-12-17T12:00:31Z',1,eligibility_revision,1,observed_at,message_id,1,'2026-12-17T12:00:01Z','2026-12-17T12:00:01Z' FROM evidence WHERE id='"+second+"'");
   s.execute("INSERT INTO memory_block(id,owner,document_id,job_id,source_id,text,observed_at,created_at) SELECT '88888888-0000-4000-8000-000000000002',j.owner,d.id,j.id,j.source_id,'The user reports preferring diagrams before code.',j.observed_at,j.created_at FROM memory_job j JOIN memory_document d ON d.owner=j.owner WHERE j.id='99999999-0000-4000-8000-000000000003'");
   assertEquals("23514",assertThrows(SQLException.class,c::commit,"A create cannot commit without its exact direct USER root").getSQLState());c.rollback();
  }
  assertEquals("1",scalar("SELECT count(*) FROM memory_block"));assertEquals("1",scalar("SELECT count(*) FROM memory_job"));
 }
 @Test @Order(41) void roundTripsNanosecondClockThroughPostgresDeadline()throws Exception{
  var clock=java.time.Clock.fixed(java.time.Instant.parse("2026-12-17T12:00:01.123456789Z"),java.time.ZoneOffset.UTC);engine(clock,new com.jellyai.gateway.OfflineMemory("success"),"preference").tick();assertEquals("1",scalar("SELECT count(*) FROM memory_block"),"A real-precision clock must not be rejected by its persisted deadline round-trip: "+scalar("SELECT state FROM memory_job"));assertEquals("PROCESSED",scalar("SELECT processing_outcome FROM evidence"));assertEquals("KNOWN",scalar("SELECT state FROM memory_call"));
 }
 @Test @Order(42) void absoluteDeadlineStillGuardsTerminalApplyAfterSql()throws Exception{
  var clock=new MutableClock();var ds=bodyTrackingDataSource(new java.util.concurrent.atomic.AtomicInteger(),"KNOWN",()->clock.advance(30));var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var worker=new com.jellyai.memory.MemoryEngine(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(j),new com.jellyai.account.OwnerFence(),new com.jellyai.memory.SyntheticMemoryFixtures(OWNER+":70000000-0000-4000-8000-000000000001:preference"),new com.jellyai.gateway.OfflineMemory("success"),clock);worker.tick();assertEquals("0",scalar("SELECT count(*) FROM memory_block"));assertEquals("0",scalar("SELECT synthesis_cursor FROM settings"));assertEquals("KNOWN",scalar("SELECT state FROM memory_call"));
 }
 @Test @Order(43) void rotatesFairlyAndDoesNotSpinOnDurableWait()throws Exception{
  var clock=new MutableClock();var other=java.util.UUID.fromString("10000000-0000-4000-8000-000000000002");var timeline=java.util.UUID.randomUUID();var turn=java.util.UUID.randomUUID();var message=java.util.UUID.randomUUID();var source=java.util.UUID.randomUUID();var j=jdbc();
  j.sql("INSERT INTO account(id,username,display_name,credential_hash,status) VALUES (?,'fixture-second-owner','Synthetic second','fixture-hash','ACTIVE')").param(other).update();j.sql("INSERT INTO settings(owner,auto_enabled,next_source_seq) VALUES (?,true,2)").param(other).update();j.sql("INSERT INTO timeline(id,owner,next_seq) VALUES (?,?,2)").params(timeline,other).update();j.sql("INSERT INTO turn(id,owner,timeline,client_id) VALUES (?,?,?,?)").params(turn,other,timeline,java.util.UUID.randomUUID()).update();j.sql("INSERT INTO message(id,owner,timeline,turn_id,seq,role,content) VALUES (?,?,?,?,1,'USER','I prefer diagrams before code.')").params(message,other,timeline,turn).update();j.sql("INSERT INTO evidence(id,owner,source_seq,message_id,observed_at,auto_allowed_at_ingest) VALUES (?,?,1,?,?,true)").params(source,other,message,java.sql.Timestamp.from(clock.now)).update();
  var count=new java.util.concurrent.atomic.AtomicInteger();var success=new com.jellyai.gateway.OfflineMemory("success");var transientMock=new com.jellyai.gateway.OfflineMemory("transient");var worker=bindingsEngine(clock,(r,d,c)->count.incrementAndGet()==1?transientMock.synthesize(r,d,c):success.synthesize(r,d,c),OWNER+":70000000-0000-4000-8000-000000000001:preference,"+other+":"+source+":preference");
  worker.tick();assertEquals(1,count.get());worker.tick();assertEquals(2,count.get());assertEquals("0",scalar("SELECT synthesis_cursor FROM settings WHERE owner='"+OWNER+"'"));assertEquals("1",scalar("SELECT synthesis_cursor FROM settings WHERE owner='"+other+"'"));worker.tick();assertEquals(2,count.get());assertEquals("1",scalar("SELECT max(slots) FROM memory_usage_day"));assertThrows(com.jellyai.conversation.ConversationFault.class,()->new com.jellyai.memory.MemoryJobs(j).get(OWNER,java.util.UUID.fromString(scalarUnchecked("SELECT id FROM memory_job WHERE owner='"+other+"'"))));
 }
 String scalarUnchecked(String query){try{return scalar(query);}catch(SQLException failure){throw new RuntimeException(failure);}}
}
