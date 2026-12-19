package com.jellyai;
import java.sql.*;import java.util.*;import java.time.*;
import org.flywaydb.core.Flyway;import org.junit.jupiter.api.*;import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;import static org.junit.jupiter.api.Assertions.*;
@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S104PostgresTest {
 static String url,user,password;static final UUID OWNER=UUID.fromString("10000000-0000-4000-8000-000000000001"),ROOT=UUID.fromString("70000000-0000-4000-8000-000000000001"),MESSAGE=UUID.fromString("60000000-0000-4000-8000-000000000001");
 static Connection db()throws SQLException{return DriverManager.getConnection(url,user,password);}static void sql(String q)throws Exception{try(var c=db();var s=c.createStatement()){s.execute(q);}}static String scalar(String q)throws Exception{try(var c=db();var s=c.createStatement();var r=s.executeQuery(q)){r.next();return r.getString(1);}}
 @BeforeAll static void fixture()throws Exception{ fixtureThrough("latest"); }
 static void fixtureThrough(String target)throws Exception{assertEquals(0,new ProcessBuilder("node","src/test/s1-03-fixture-check.mjs").inheritIO().start().waitFor());url=System.getenv("JELLY_TEST_DB_URL");user=System.getenv("JELLY_TEST_DB_USER");password=System.getenv("JELLY_TEST_DB_PASSWORD");Flyway.configure().dataSource(url,user,password).target("3").load().migrate();
 sql("INSERT INTO account VALUES ('"+OWNER+"','recall-owner','Synthetic owner','fixture-hash','ACTIVE');INSERT INTO settings(owner) VALUES ('"+OWNER+"');INSERT INTO timeline(id,owner) VALUES ('20000000-0000-4000-8000-000000000001','"+OWNER+"');INSERT INTO turn(id,owner,timeline,client_id) VALUES ('30000000-0000-4000-8000-000000000001','"+OWNER+"','20000000-0000-4000-8000-000000000001','40000000-0000-4000-8000-000000000001');INSERT INTO message(id,owner,timeline,turn_id,seq,role,content) VALUES ('"+MESSAGE+"','"+OWNER+"','20000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001',1,'USER','I prefer diagrams before code.');INSERT INTO evidence(id,owner,source_seq,message_id,observed_at) VALUES ('"+ROOT+"','"+OWNER+"',1,'"+MESSAGE+"','2026-12-18T00:00:00Z');UPDATE settings SET next_source_seq=2");Flyway.configure().dataSource(url,user,password).target(target).load().migrate();}
 @Test void additiveV4PreservesV3AndCreatesConstrainedRecallStorage()throws Exception{
  assertEquals("t",scalar("SELECT to_regclass('recall_attestation') IS NOT NULL"),"V4 must add exact-content attestation storage");
  assertEquals("t",scalar("SELECT to_regclass('recall_grant') IS NOT NULL"));assertEquals("t",scalar("SELECT to_regclass('attempt_context_binding') IS NOT NULL"));
  assertEquals("I prefer diagrams before code.|false|false|1",scalar("SELECT m.content||'|'||s.auto_enabled||'|'||s.recall_enabled||'|'||e.eligibility_revision FROM message m JOIN evidence e ON e.message_id=m.id JOIN settings s ON s.owner=e.owner"));
  try(var c=db();var s=c.createStatement()){c.setAutoCommit(false);assertThrows(SQLException.class,()->s.execute("INSERT INTO recall_grant(owner,source_id,purpose,enabled,revision,policy_epoch) VALUES ('"+OWNER+"','"+ROOT+"','DERIVED_RECALL',true,1,1)"));c.rollback();}
 }

 static class MutableClock extends Clock {Instant now=Instant.parse("2026-12-18T00:00:01Z");public Instant instant(){return now;}public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId z){return this;}void advance(long seconds){now=now.plusSeconds(seconds);}}
 org.springframework.jdbc.datasource.DriverManagerDataSource ds(){return new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);}
 com.jellyai.evidence.RecallGrants grants(Clock clock){var ds=ds();var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);return new com.jellyai.evidence.RecallGrants(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(j),new com.jellyai.account.OwnerFence(),clock);}
 @BeforeEach void reset()throws Exception{sql("DELETE FROM attempt_memory_root;DELETE FROM attempt_context_binding;DELETE FROM attempt_evidence;DELETE FROM recall_grant;DELETE FROM recall_attestation;DELETE FROM memory_block_source;DELETE FROM memory_block;DELETE FROM memory_document;DELETE FROM memory_call;DELETE FROM memory_usage_day;DELETE FROM memory_job;DELETE FROM evidence WHERE id<>'70000000-0000-4000-8000-000000000001';DELETE FROM message WHERE id<>'60000000-0000-4000-8000-000000000001';UPDATE turn SET selected_attempt=NULL;DELETE FROM attempt;DELETE FROM usage_day;DELETE FROM turn WHERE id<>'30000000-0000-4000-8000-000000000001';UPDATE timeline SET next_seq=2;UPDATE settings SET next_source_seq=2,synthesis_cursor=0;UPDATE evidence SET state='ACTIVE',observed_at='2026-12-18T00:00:00Z',eligibility_revision=1,synthesis_excluded=false,processing_outcome='PENDING',processing_reason=NULL;UPDATE message SET content='I prefer diagrams before code.' WHERE id='"+MESSAGE+"';UPDATE settings SET auto_enabled=false,recall_enabled=false,epoch=1");}
 @Test void attestsOnlyExactEligibleAuthorizedUtf8AndNeverBackfillsExpiredRoots()throws Exception{
  var clock=new MutableClock();var all=java.util.EnumSet.allOf(com.jellyai.evidence.RecallGrants.Purpose.class);var service=grants(clock);
  assertTrue(service.certify(OWNER,ROOT,"preference",all),"An explicit fixture grant must be bound to a verified exact eligible USER body");
  assertEquals("2",scalar("SELECT count(*) FROM recall_grant WHERE enabled"));assertEquals("EXACT_AUTHORIZED_USER_UTF8|preference|1",scalar("SELECT provenance||'|'||fixture_id||'|'||verification_epoch FROM recall_attestation"));
  assertEquals("false",scalar("SELECT (to_jsonb(a)::text LIKE '%I prefer diagrams%')::text FROM recall_attestation a"));
  assertFalse(service.certify(OWNER,ROOT,"summary",all),"A caller label cannot replace an immutable attestation or restore grants");
  sql("DELETE FROM recall_grant;DELETE FROM recall_attestation;UPDATE message SET content='I prefer diagrams before code. ' WHERE id='"+MESSAGE+"'");assertFalse(service.certify(OWNER,ROOT,"preference",all));
  sql("UPDATE message SET content='I prefer diagrams before code.' WHERE id='"+MESSAGE+"'");assertFalse(service.certify(UUID.randomUUID(),ROOT,"preference",all));assertFalse(service.certify(OWNER,ROOT,"unknown",all));
  for(String observed:List.of("2026-11-18T00:00:01Z","2026-12-18T00:00:02Z")){sql("UPDATE evidence SET observed_at='"+observed+"'");assertFalse(service.certify(OWNER,ROOT,"preference",all));}
  assertEquals("0",scalar("SELECT count(*) FROM recall_attestation"));
 }

 @Test void revokesOnlyOnePurposeDurablyWithoutReloadRestoringIt()throws Exception{
  var clock=new MutableClock();var all=EnumSet.allOf(com.jellyai.evidence.RecallGrants.Purpose.class);var service=grants(clock);assertTrue(service.certify(OWNER,ROOT,"preference",all));
  assertTrue(service.revoke(OWNER,ROOT,com.jellyai.evidence.RecallGrants.Purpose.RECENT_RECALL),"An explicit purpose revocation must be durable");
  assertEquals("DERIVED_RECALL|true|1|2",scalar("SELECT purpose||'|'||enabled||'|'||revision||'|'||policy_epoch FROM recall_grant WHERE purpose='DERIVED_RECALL'"));assertEquals("false|2|3",scalar("SELECT enabled||'|'||revision||'|'||policy_epoch FROM recall_grant WHERE purpose='RECENT_RECALL'"));assertEquals("3",scalar("SELECT epoch FROM settings"));
  var restarted=grants(clock);assertFalse(restarted.certify(OWNER,ROOT,"preference",all));assertFalse(restarted.revoke(OWNER,ROOT,com.jellyai.evidence.RecallGrants.Purpose.RECENT_RECALL));assertEquals("3",scalar("SELECT epoch FROM settings"));
  assertTrue(restarted.revoke(OWNER,ROOT,com.jellyai.evidence.RecallGrants.Purpose.DERIVED_RECALL));assertEquals("0",scalar("SELECT count(*) FROM recall_grant WHERE enabled"));assertEquals("4",scalar("SELECT epoch FROM settings"));
 }

 java.util.List<com.jellyai.evidence.RecallSources.Root> roots(UUID owner,com.jellyai.evidence.RecallGrants.Purpose purpose,Instant now){var ds=ds();var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);return new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds)).execute(status->new com.jellyai.evidence.RecallSources(j,new com.jellyai.account.OwnerPolicies(j)).authorized(owner,purpose,now));}
 @Test void authorizesEachPurposeWithoutReadingExpiredBodyAndRejectsIdentityDrift()throws Exception{
  var clock=new MutableClock();var recent=com.jellyai.evidence.RecallGrants.Purpose.RECENT_RECALL;var derived=com.jellyai.evidence.RecallGrants.Purpose.DERIVED_RECALL;
  assertTrue(grants(clock).certify(OWNER,ROOT,"preference",EnumSet.allOf(com.jellyai.evidence.RecallGrants.Purpose.class)));sql("UPDATE settings SET recall_enabled=true");
  assertEquals(1,roots(OWNER,derived,clock.instant()).size(),"A separately granted, exactly attested root must authorize derived recall");assertEquals(1,roots(OWNER,recent,clock.instant()).size());
  sql("UPDATE evidence SET synthesis_excluded=true,auto_allowed_at_ingest=false,metadata_visible=false,eligibility_revision=eligibility_revision+1");assertEquals(1,roots(OWNER,derived,clock.instant()).size());
  assertTrue(grants(clock).revoke(OWNER,ROOT,recent));assertEquals(0,roots(OWNER,recent,clock.instant()).size());assertEquals(1,roots(OWNER,derived,clock.instant()).size());
  clock.advance(31*86400);assertEquals(1,roots(OWNER,derived,clock.instant()).size(),"Derived root validation has no raw-retention dependency");assertEquals(0,roots(OWNER,recent,clock.instant()).size());
  assertEquals(0,roots(UUID.randomUUID(),derived,clock.instant()).size());
  for(String state:List.of("SUPPRESSED","PURGED")){sql("UPDATE evidence SET state='"+state+"'");assertTrue(roots(OWNER,derived,clock.instant()).isEmpty());}
  sql("UPDATE evidence SET state='ACTIVE';UPDATE settings SET recall_enabled=false");assertTrue(roots(OWNER,derived,clock.instant()).isEmpty());sql("UPDATE settings SET recall_enabled=true;UPDATE message SET content='Different synthetic bytes' WHERE id='"+MESSAGE+"'");assertTrue(roots(OWNER,derived,clock.instant()).isEmpty(),"A retained message mutation invalidates prior exact attestation without reading it");
  sql("UPDATE message SET content='I prefer diagrams before code.' WHERE id='"+MESSAGE+"'");assertTrue(roots(OWNER,derived,clock.instant()).isEmpty());assertFalse(grants(clock).certify(OWNER,ROOT,"preference",EnumSet.allOf(com.jellyai.evidence.RecallGrants.Purpose.class)));
 }

 UUID append(String text,Instant observed)throws Exception{UUID root=UUID.randomUUID(),message=UUID.randomUUID(),turn=UUID.randomUUID();long seq=Long.parseLong(scalar("UPDATE settings SET next_source_seq=next_source_seq+1 RETURNING next_source_seq-1"));long messageSeq=Long.parseLong(scalar("UPDATE timeline SET next_seq=next_seq+1 RETURNING next_seq-1"));sql("INSERT INTO turn(id,owner,timeline,client_id) VALUES ('"+turn+"','"+OWNER+"','20000000-0000-4000-8000-000000000001','"+UUID.randomUUID()+"');INSERT INTO message(id,owner,timeline,turn_id,seq,role,content) VALUES ('"+message+"','"+OWNER+"','20000000-0000-4000-8000-000000000001','"+turn+"',"+messageSeq+",'USER','"+text.replace("'","''")+"');INSERT INTO evidence(id,owner,source_seq,message_id,observed_at) VALUES ('"+root+"','"+OWNER+"',"+seq+",'"+message+"','"+observed+"')");return root;}
 void blockA(Clock clock)throws Exception{sql("UPDATE settings SET auto_enabled=true;UPDATE evidence SET auto_allowed_at_ingest=true");var ds=ds();var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);new com.jellyai.memory.MemoryEngine(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(j),new com.jellyai.account.OwnerFence(),new com.jellyai.memory.SyntheticMemoryFixtures(OWNER+":"+ROOT+":preference"),new com.jellyai.gateway.OfflineMemory("success"),clock).tick();assertEquals("1",scalar("SELECT count(*) FROM memory_block"));sql("UPDATE settings SET auto_enabled=false");}
 com.jellyai.context.RecallPacking.Packed compose(Clock clock,UUID current,String input){var ds=ds();var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);return new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds)).execute(status->new com.jellyai.context.RecallContext(j,new com.jellyai.account.OwnerPolicies(j),clock).assemble(OWNER,current,input,"UTC","vi-VN"));}
 @Test void composesOldDerivedAndDistinctRecentBeforeLimitsWithCorrectionAndCurrentRootOmission()throws Exception{
  var clock=new MutableClock();assertTrue(grants(clock).certify(OWNER,ROOT,"preference",EnumSet.allOf(com.jellyai.evidence.RecallGrants.Purpose.class)));blockA(clock);clock.advance(31*86400);
  UUID b=append("I prefer a short summary after examples.",clock.instant());assertTrue(grants(clock).certify(OWNER,b,"summary",Set.of(com.jellyai.evidence.RecallGrants.Purpose.RECENT_RECALL)));
  for(int i=0;i<13;i++){clock.advance(1);UUID irrelevant=append("Synthetic unrelated weather preference.",clock.instant());assertTrue(grants(clock).certify(OWNER,irrelevant,"irrelevant",Set.of(com.jellyai.evidence.RecallGrants.Purpose.RECENT_RECALL)));}
  sql("UPDATE settings SET recall_enabled=true");var paired=compose(clock,UUID.randomUUID(),"How should you explain code to me?");assertEquals(2,paired.units().size(),"Derived A and distinct recent B survive thirteen newer irrelevant roots before candidate limits");assertEquals(ROOT,paired.units().get(0).root().id());assertTrue(paired.units().get(0).derived());assertEquals(b,paired.units().get(1).root().id());assertFalse(paired.units().get(1).derived());
  assertEquals(2,compose(clock,UUID.randomUUID(),"Cách giải thích mã").units().size());assertEquals(List.of(b),compose(clock,UUID.randomUUID(),"Correction: show code before diagrams.").units().stream().map(u->u.root().id()).toList());assertEquals(2,compose(clock,UUID.randomUUID(),"A fictional character says: Correction: show code before diagrams.").units().size());
  assertEquals(List.of(b),compose(clock,ROOT,"How should you explain code to me?").units().stream().map(u->u.root().id()).toList());assertEquals(List.of(ROOT),compose(clock,b,"How should you explain code to me?").units().stream().map(u->u.root().id()).toList());
  sql("UPDATE memory_block SET state='SUPPRESSED'");assertEquals(List.of(b),compose(clock,UUID.randomUUID(),"How should you explain code to me?").units().stream().map(u->u.root().id()).toList());
  sql("UPDATE memory_block SET state='ACTIVE'");sql("DELETE FROM memory_block_source");assertEquals(1,compose(clock,UUID.randomUUID(),"How should you explain code to me?").units().size());sql("UPDATE settings SET recall_enabled=false");assertTrue(compose(clock,UUID.randomUUID(),"How should you explain code to me?").units().isEmpty());
 }

 com.jellyai.conversation.ConversationStore store(Clock clock){var ds=ds();var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var policies=new com.jellyai.account.OwnerPolicies(j);return new com.jellyai.conversation.ConversationStore(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),policies,new com.jellyai.evidence.UserEvidence(j,policies),new com.jellyai.context.SyntheticContext(clock),clock);}
 com.jellyai.conversation.AttemptLifecycle lifecycle(Clock clock){var ds=ds();var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var policies=new com.jellyai.account.OwnerPolicies(j);return new com.jellyai.conversation.AttemptLifecycle(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),policies,new com.jellyai.evidence.UserEvidence(j,policies),new com.jellyai.context.SyntheticContext(clock),clock,new com.jellyai.account.OwnerFence());}
 UUID paired(Clock clock)throws Exception{assertTrue(grants(clock).certify(OWNER,ROOT,"preference",EnumSet.allOf(com.jellyai.evidence.RecallGrants.Purpose.class)));blockA(clock);var b=append("I prefer a short summary after examples.",clock.instant());assertTrue(grants(clock).certify(OWNER,b,"summary",Set.of(com.jellyai.evidence.RecallGrants.Purpose.RECENT_RECALL)));sql("UPDATE settings SET recall_enabled=true");return b;}
 @Test void normalAdmissionBindsExactEnvelopeAndOnlyAdmittedLineageWithoutPromptStorage()throws Exception{
  var clock=new MutableClock();UUID b=paired(clock);var receipt=store(clock).accept(OWNER,UUID.randomUUID(),"How should you explain code to me?").receipt();var lifecycle=lifecycle(clock);var dispatch=lifecycle.prepareWorker(lifecycle.claim(receipt.attemptId()).orElseThrow()).orElseThrow();var tree=tools.jackson.databind.json.JsonMapper.builder().build().readTree(dispatch.envelope().serialized());assertTrue(tree.has("recall"),"The actual Conversation admission must compose authorized recall");assertEquals(2,tree.get("recall").size());
  assertEquals("2|3",scalar("SELECT recall_count||'|'||lineage_count FROM attempt_context_binding"));assertEquals("2",scalar("SELECT count(*) FROM attempt_evidence"));assertEquals("1",scalar("SELECT count(*) FROM attempt_memory_root"));assertEquals("false",scalar("SELECT (to_jsonb(b)::text LIKE '%diagrams%')::text FROM attempt_context_binding b"));assertEquals("false",scalar("SELECT (admitted_metadata::text LIKE '%diagrams%')::text FROM attempt_memory_root"));
  assertEquals(com.jellyai.context.RecallCatalog.digest(dispatch.envelope().serialized()),scalar("SELECT envelope_digest FROM attempt_context_binding"));assertEquals(dispatch.reservationId().toString(),scalar("SELECT reservation_id FROM attempt_context_binding"));assertEquals("14000",scalar("SELECT reserved_units FROM usage_day"));
 }

 record Work(com.jellyai.conversation.AttemptLifecycle lifecycle,com.jellyai.conversation.AttemptLifecycle.Dispatch dispatch,UUID b,UUID turn){}
 Work ready(MutableClock clock)throws Exception{UUID b=paired(clock);var receipt=store(clock).accept(OWNER,UUID.randomUUID(),"How should you explain code to me?").receipt();var lifecycle=lifecycle(clock);return new Work(lifecycle,lifecycle.prepareWorker(lifecycle.claim(receipt.attemptId()).orElseThrow()).orElseThrow(),b,receipt.turnId());}
 void damage(String kind,Work work)throws Exception{
  switch(kind){
   case "missing-recent"->sql("DELETE FROM attempt_evidence WHERE use_purpose='RECENT_RECALL'");case "missing-derived"->sql("DELETE FROM attempt_memory_root");
   case "additional"->sql("INSERT INTO attempt_evidence(owner,attempt_id,evidence_id,use_purpose) SELECT owner,id,'"+ROOT+"','CURRENT_INPUT' FROM attempt");
   case "metadata"->sql("UPDATE attempt_memory_root SET admitted_metadata=admitted_metadata||'{\"tamper\":true}'::jsonb");
   case "digest"->sql("UPDATE attempt_context_binding SET envelope_digest=repeat('0',64)");case "count"->sql("UPDATE attempt_context_binding SET recall_count=1");case "binding-token"->sql("UPDATE attempt_context_binding SET lease_token='99999999-0000-4000-8000-000000000001'");
   case "root-revision"->sql("UPDATE evidence SET eligibility_revision=eligibility_revision+1 WHERE id='"+work.b()+"'");case "block-revision"->sql("UPDATE memory_block SET version=version+1");
   case "message-drift"->sql("UPDATE message SET content=content||' ' WHERE id=(SELECT message_id FROM evidence WHERE id='"+work.b()+"')");
   case "grant-revision"->sql("UPDATE recall_grant SET revision=revision+1 WHERE source_id='"+work.b()+"'");case "missing-binding"->sql("DELETE FROM attempt_context_binding");
   default->throw new IllegalArgumentException(kind);
  }
 }
 @Test void rejectsMissingAdditionalChangedOrUnboundFrozenLineageBeforeActualHandoff()throws Exception{
  for(String kind:List.of("missing-recent","missing-derived","additional","metadata","digest","count","binding-token","root-revision","block-revision","message-drift","grant-revision","missing-binding")){
   reset();var work=ready(new MutableClock());damage(kind,work);var calls=new java.util.concurrent.atomic.AtomicInteger();var task=new java.util.concurrent.FutureTask<Void>(()->{calls.incrementAndGet();return null;});
   assertFalse(work.lifecycle().initiate(work.dispatch(),task),"A frozen-set mismatch must not reach mock: "+kind);assertEquals(0,calls.get());assertEquals("RELEASED|0",scalar("SELECT reservation_state||'|'||charged_units FROM attempt"));assertEquals("0|0",scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));work.lifecycle().forgetPending(work.dispatch());
  }
 }
 @Test void rejectsSubstitutedSameSizeEnvelopeAndPreservesExactBindingOnRenewal()throws Exception{
  var clock=new MutableClock();var work=ready(clock);String digest=scalar("SELECT lineage_digest FROM attempt_context_binding");clock.advance(1);assertTrue(work.lifecycle().renew(work.dispatch().claim()));assertEquals(digest,scalar("SELECT lineage_digest FROM attempt_context_binding"));
  var original=work.dispatch();var text=original.envelope().serialized().replace("short summary","short SUMMARY");assertNotEquals(text,original.envelope().serialized());assertEquals(original.envelope().units(),text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length);
  var substituted=new com.jellyai.conversation.AttemptLifecycle.Dispatch(original.claim(),new com.jellyai.context.SyntheticContext.Envelope(text,original.envelope().units(),original.envelope().identityVersion(),original.envelope().identityHash()),original.deadline(),original.remainingNanos(),original.reservationId());
  assertFalse(work.lifecycle().initiate(substituted,new java.util.concurrent.FutureTask<Void>(()->{fail("Substituted envelope reached mock");return null;})),"Same byte count is not envelope identity");
 }

 com.jellyai.gateway.ModelGateway.Result handedOff(Work work,Clock clock)throws Exception{
  var task=new java.util.concurrent.FutureTask<com.jellyai.gateway.ModelGateway.Result>(()->new com.jellyai.gateway.OfflineGateway(clock,"success",0).generate(work.dispatch().envelope(),work.dispatch().deadline(),()->false));assertTrue(work.lifecycle().initiate(work.dispatch(),task));return task.get(5,java.util.concurrent.TimeUnit.SECONDS);
 }
 @Test void deniesChangedFrozenSetAtTerminalButSettlesKnownKeyedUsageExactlyOnce()throws Exception{
  for(String kind:List.of("missing-recent","missing-derived","additional","metadata","digest","count","binding-token","root-revision","block-revision","message-drift","grant-revision","missing-binding")){
   reset();var clock=new MutableClock();var work=ready(clock);var result=handedOff(work,clock);damage(kind,work);
   assertFalse(work.lifecycle().finish(work.dispatch(),result,1),"An in-flight stale frozen set must not publish: "+kind);assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));assertEquals("SETTLED_KNOWN",scalar("SELECT reservation_state FROM attempt"));assertEquals("0",scalar("SELECT reserved_units FROM usage_day"));
   String used=scalar("SELECT used_units FROM usage_day");assertEquals(Integer.toString(result.usage().inputUnits()+result.usage().outputUnits()),used);assertFalse(work.lifecycle().finish(work.dispatch(),result,1));assertEquals(used,scalar("SELECT used_units FROM usage_day"));work.lifecycle().forgetPending(work.dispatch());
  }
 }
 @Test void normalCompletionAndManualRetryKeepCurrentOnlyAndNeverRedispatchAfterRestart()throws Exception{
  var clock=new MutableClock();var work=ready(clock);var result=handedOff(work,clock);assertTrue(work.lifecycle().finish(work.dispatch(),result,1));assertEquals("COMPLETED",scalar("SELECT status FROM attempt"));assertEquals("1",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
  // A separate failed follow-up permits the existing explicit retry entry point.
  var receipt=store(clock).accept(OWNER,UUID.randomUUID(),"How should you explain code to me?").receipt();var lifecycle=lifecycle(clock);var dispatch=lifecycle.prepareWorker(lifecycle.claim(receipt.attemptId()).orElseThrow()).orElseThrow();
  var failure=new com.jellyai.gateway.ModelGateway.Result(com.jellyai.gateway.ModelGateway.Kind.FAILURE,null,"PROVIDER_UNAVAILABLE",com.jellyai.gateway.ModelGateway.Usage.unknown());assertFalse(lifecycle.finish(dispatch,failure,1));lifecycle.forgetPending(dispatch);
  var retry=store(clock).retry(OWNER,receipt.turnId(),UUID.randomUUID()).receipt();var resumed=lifecycle(clock);var currentOnly=resumed.prepareWorker(resumed.claim(retry.attemptId()).orElseThrow()).orElseThrow();assertFalse(tools.jackson.databind.json.JsonMapper.builder().build().readTree(currentOnly.envelope().serialized()).has("recall"));
  assertEquals("1",scalar("SELECT count(*) FROM attempt_evidence WHERE attempt_id='"+retry.attemptId()+"'"));assertEquals("0",scalar("SELECT count(*) FROM attempt_memory_root WHERE attempt_id='"+retry.attemptId()+"'"));assertEquals("0",scalar("SELECT recall_count FROM attempt_context_binding WHERE attempt_id='"+retry.attemptId()+"'"));
  // No local immutable bytes/permit survive replacement of the lifecycle instance.
  var restarted=lifecycle(clock);assertTrue(restarted.claim(retry.attemptId()).isEmpty());assertFalse(restarted.initiate(currentOnly,new java.util.concurrent.FutureTask<Void>(()->{fail("Restart redispatched an admitted attempt");return null;})));clock.advance(30);restarted.recover();assertEquals("FAILED|SETTLED_CONSERVATIVE|14000",scalar("SELECT status||'|'||reservation_state||'|'||charged_units FROM attempt WHERE id='"+retry.attemptId()+"'"));
 }

 javax.sql.DataSource observeSql(java.util.function.BiConsumer<String,Boolean> observer){return observeSql(observer,ignored->{});}
 javax.sql.DataSource observeSql(java.util.function.BiConsumer<String,Boolean> observer,java.util.function.Consumer<UUID> bodyRead){var delegate=ds();return new org.springframework.jdbc.datasource.AbstractDataSource(){public Connection getConnection(String username,String password)throws SQLException{return getConnection();}public Connection getConnection()throws SQLException{
  var connection=delegate.getConnection();return (Connection)java.lang.reflect.Proxy.newProxyInstance(Connection.class.getClassLoader(),new Class<?>[]{Connection.class},(proxy,method,args)->{
   if(method.getName().equals("prepareStatement")&&args[0] instanceof String statement){
    var prepared=(PreparedStatement)method.invoke(connection,args);var boundMessage=new java.util.concurrent.atomic.AtomicReference<UUID>();return java.lang.reflect.Proxy.newProxyInstance(PreparedStatement.class.getClassLoader(),new Class<?>[]{PreparedStatement.class},(p,m,a)->{
     if(statement.startsWith("SELECT content FROM message") && m.getName().equals("setObject") && a[0].equals(2) && a[1] instanceof UUID id)boundMessage.set(id);
     if(m.getName().startsWith("execute") && boundMessage.get()!=null)bodyRead.accept(boundMessage.get());
     boolean execute=m.getName().startsWith("execute");if(execute)observer.accept(statement,false);Object result;try{result=m.invoke(prepared,a);}catch(java.lang.reflect.InvocationTargetException failure){throw failure.getCause();}if(execute)observer.accept(statement,true);return result;
    });
   }
   if(method.getName().equals("commit"))observer.accept("COMMIT",false);
   Object result;try{result=method.invoke(connection,args);}catch(java.lang.reflect.InvocationTargetException failure){throw failure.getCause();}if(method.getName().equals("commit"))observer.accept("COMMIT",true);return result;
  });
 }};}
 com.jellyai.conversation.AttemptLifecycle lifecycle(Clock clock,javax.sql.DataSource ds,com.jellyai.account.OwnerFence fence){var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var p=new com.jellyai.account.OwnerPolicies(j);return new com.jellyai.conversation.AttemptLifecycle(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),p,new com.jellyai.evidence.UserEvidence(j,p),new com.jellyai.context.SyntheticContext(clock),clock,fence);}
 Work nearCutoff(MutableClock clock,javax.sql.DataSource ds)throws Exception{
  assertTrue(grants(clock).certify(OWNER,ROOT,"preference",EnumSet.allOf(com.jellyai.evidence.RecallGrants.Purpose.class)));blockA(clock);UUID b=append("I prefer a short summary after examples.",clock.instant().minus(Duration.ofDays(30)).plusSeconds(1));assertTrue(grants(clock).certify(OWNER,b,"summary",Set.of(com.jellyai.evidence.RecallGrants.Purpose.RECENT_RECALL)));sql("UPDATE settings SET recall_enabled=true");var r=store(clock).accept(OWNER,UUID.randomUUID(),"How should you explain code to me?").receipt();var life=lifecycle(clock,ds,new com.jellyai.account.OwnerFence());return new Work(life,life.prepareWorker(life.claim(r.attemptId()).orElseThrow()).orElseThrow(),b,r.turnId());
 }
 @Test void priorLeaseExpiresDuringFrozenValidation()throws Exception{
  reset();var clock=new MutableClock();paired(clock);
  var armed=new java.util.concurrent.atomic.AtomicBoolean();
  var observed=observeSql((q,after)->{
   if(after&&q.startsWith("SELECT * FROM attempt_context_binding")&&armed.compareAndSet(true,false))clock.advance(1);
  });
  var receipt=store(clock).accept(OWNER,UUID.randomUUID(),"How should you explain code to me?").receipt();
  var life=lifecycle(clock,observed,new com.jellyai.account.OwnerFence());
  var dispatch=life.prepareWorker(life.claim(receipt.attemptId()).orElseThrow()).orElseThrow();
  var expiry=clock.instant().plusSeconds(1);
  assertTrue(expiry.isBefore(dispatch.deadline()));
  sql("UPDATE attempt SET lease_until='"+expiry+"'");
  var calls=new java.util.concurrent.atomic.AtomicInteger();
  var task=new java.util.concurrent.FutureTask<Void>(()->{calls.incrementAndGet();return null;});
  armed.set(true);
  try{
   boolean started=life.initiate(dispatch,task);
   assertEquals(expiry,clock.instant());
   assertFalse(started,"Renewal must not revive a lease that expired during frozen validation");
   assertFalse(life.renew(dispatch.claim()));
   assertEquals(0,calls.get());
   assertEquals("FAILED|LEASE_EXPIRED|RELEASED|0|false",scalar("SELECT status||'|'||error_code||'|'||reservation_state||'|'||charged_units||'|'||dispatch_permitted FROM attempt"));
   assertEquals("0|0",scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));
  }finally{life.forgetPending(dispatch);}
 }
 @Test void rechecksTemporalLimitAfterFinalSqlAndCommitBeforeActualHandoff()throws Exception{
  for(String boundary:List.of("UPDATE attempt SET lease_until=","COMMIT")){
   reset();var clock=new MutableClock();var armed=new java.util.concurrent.atomic.AtomicBoolean();var fired=new java.util.concurrent.atomic.AtomicBoolean();var ds=observeSql((q,after)->{if(after&&armed.get()&&q.startsWith(boundary)&&fired.compareAndSet(false,true))clock.advance(1);});var work=nearCutoff(clock,ds);armed.set(true);var calls=new java.util.concurrent.atomic.AtomicInteger();
   assertFalse(work.lifecycle().initiate(work.dispatch(),new java.util.concurrent.FutureTask<Void>(()->{calls.incrementAndGet();return null;})),"A recent root expiring after final SQL/commit must not reach mock: "+boundary);assertTrue(fired.get());assertEquals(0,calls.get());assertEquals("RELEASED|0",scalar("SELECT reservation_state||'|'||charged_units FROM attempt"));
  }
 }
 @Test void rollsBackExpiredTerminalPublicationAndSettlesKnownUsageAfterLastWrite()throws Exception{
  var clock=new MutableClock();var armed=new java.util.concurrent.atomic.AtomicBoolean();var fired=new java.util.concurrent.atomic.AtomicBoolean();var ds=observeSql((q,after)->{if(after&&armed.get()&&q.startsWith("INSERT INTO message")&&fired.compareAndSet(false,true))clock.advance(1);});var work=nearCutoff(clock,ds);var result=handedOff(work,clock);String sequence=scalar("SELECT next_seq FROM timeline");armed.set(true);
  assertFalse(work.lifecycle().finish(work.dispatch(),result,1),"Expiry during final SQL must roll back assistant publication");assertTrue(fired.get());assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));assertEquals(sequence,scalar("SELECT next_seq FROM timeline"));assertEquals("SETTLED_KNOWN",scalar("SELECT reservation_state FROM attempt"));assertEquals("0",scalar("SELECT reserved_units FROM usage_day"));
 }

 @Test void derivedAndValidationNeverReadExpiredRawAndIrrelevantCandidatesNeverReadBodies()throws Exception{
  var clock=new MutableClock();assertTrue(grants(clock).certify(OWNER,ROOT,"preference",EnumSet.allOf(com.jellyai.evidence.RecallGrants.Purpose.class)));blockA(clock);clock.advance(31*86400);UUID b=append("I prefer a short summary after examples.",clock.instant());assertTrue(grants(clock).certify(OWNER,b,"summary",Set.of(com.jellyai.evidence.RecallGrants.Purpose.RECENT_RECALL)));
  for(int i=0;i<13;i++){var irrelevant=append("Synthetic unrelated weather preference.",clock.instant());assertTrue(grants(clock).certify(OWNER,irrelevant,"irrelevant",Set.of(com.jellyai.evidence.RecallGrants.Purpose.RECENT_RECALL)));}sql("UPDATE settings SET recall_enabled=true");
  var reads=new java.util.concurrent.atomic.AtomicInteger();var ds=observeSql((q,after)->{if(!after&&q.startsWith("SELECT content FROM message"))reads.incrementAndGet();});var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var context=new com.jellyai.context.RecallContext(j,new com.jellyai.account.OwnerPolicies(j),clock);var tx=new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds));var packed=tx.execute(status->context.assemble(OWNER,UUID.randomUUID(),"How should you explain code to me?","UTC","vi-VN"));assertEquals(2,packed.units().size());assertEquals(1,reads.get(),"Only the one relevant eligible B body may be read; expired A and 13 irrelevant roots are metadata-only");reads.set(0);assertTrue(Boolean.TRUE.equals(tx.execute(status->context.valid(OWNER,packed.units(),clock.instant()))));assertEquals(0,reads.get(),"Frozen validation reads neither expired raw nor a copy of recent raw");
  sql("DELETE FROM recall_grant WHERE source_id='"+ROOT+"';DELETE FROM recall_attestation WHERE source_id='"+ROOT+"'");assertEquals(List.of(b),tx.execute(status->context.assemble(OWNER,UUID.randomUUID(),"How should you explain code to me?","UTC","vi-VN")).units().stream().map(u->u.root().id()).toList());assertFalse(grants(clock).certify(OWNER,ROOT,"preference",EnumSet.allOf(com.jellyai.evidence.RecallGrants.Purpose.class)),"An expired unattested root is never backfilled");
 }
 @Test void boundsCatalogAndRechecksRawUtcEqualityFutureAndCatalogDrift()throws Exception{
  var clock=new MutableClock();assertTrue(grants(clock).certify(OWNER,ROOT,"preference",Set.of(com.jellyai.evidence.RecallGrants.Purpose.RECENT_RECALL)));sql("UPDATE settings SET recall_enabled=true");var purpose=com.jellyai.evidence.RecallGrants.Purpose.RECENT_RECALL;
  assertTrue(roots(OWNER,purpose,Instant.parse("2026-12-17T23:59:59Z")).isEmpty());assertEquals(1,roots(OWNER,purpose,Instant.parse("2027-01-16T23:59:59.999999Z")).size());assertTrue(roots(OWNER,purpose,Instant.parse("2027-01-17T00:00:00Z")).isEmpty());assertTrue(roots(OWNER,purpose,Instant.parse("2027-01-17T00:00:00.000001Z")).isEmpty());
  sql("UPDATE recall_attestation SET catalog_version='untrusted-version'");assertTrue(roots(OWNER,purpose,clock.instant()).isEmpty());assertFalse(grants(clock).certify(OWNER,ROOT,"preference",Set.of(purpose)));sql("UPDATE recall_attestation SET catalog_version='s104-catalog-v1'");
  for(int i=0;i<31;i++)assertTrue(grants(clock).certify(OWNER,append("Synthetic unrelated weather preference.",clock.instant()),"irrelevant",Set.of(purpose)));UUID overflow=append("Synthetic unrelated weather preference.",clock.instant());assertFalse(grants(clock).certify(OWNER,overflow,"irrelevant",Set.of(purpose)));assertEquals("32",scalar("SELECT count(*) FROM recall_attestation"));
 }
 @Test void sharedFenceAllowsRevocationDuringWaitAndPreventsStalePublicationWithKnownSettlement()throws Exception{
  for(var purpose:com.jellyai.evidence.RecallGrants.Purpose.values()){
   reset();var clock=new MutableClock();UUID b=paired(clock);var ds=ds();var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var fence=new com.jellyai.account.OwnerFence();var p=new com.jellyai.account.OwnerPolicies(j);var grants=new com.jellyai.evidence.RecallGrants(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),p,fence,clock);var r=store(clock).accept(OWNER,UUID.randomUUID(),"How should you explain code to me?").receipt();var life=lifecycle(clock,ds,fence);var dispatch=life.prepareWorker(life.claim(r.attemptId()).orElseThrow()).orElseThrow();var entered=new java.util.concurrent.CountDownLatch(1);var release=new java.util.concurrent.CountDownLatch(1);var calls=new java.util.concurrent.atomic.AtomicInteger();
   var task=new java.util.concurrent.FutureTask<com.jellyai.gateway.ModelGateway.Result>(()->{calls.incrementAndGet();entered.countDown();assertTrue(release.await(10,java.util.concurrent.TimeUnit.SECONDS));return new com.jellyai.gateway.OfflineGateway(clock,"recall-proof",0).generate(dispatch.envelope(),dispatch.deadline(),()->false);});
   try(var pool=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()){
    assertTrue(life.initiate(dispatch,task));assertTrue(entered.await(5,java.util.concurrent.TimeUnit.SECONDS));UUID source=purpose==com.jellyai.evidence.RecallGrants.Purpose.DERIVED_RECALL?ROOT:b;
    assertTrue(pool.submit(()->grants.revoke(OWNER,source,purpose)).get(5,java.util.concurrent.TimeUnit.SECONDS),"Model wait cannot hold the shared owner fence or SQL locks");release.countDown();var result=task.get(5,java.util.concurrent.TimeUnit.SECONDS);assertFalse(life.finish(dispatch,result,1));assertEquals(1,calls.get());assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));assertEquals("SETTLED_KNOWN",scalar("SELECT reservation_state FROM attempt"));assertTrue(lifecycle(clock).claim(r.attemptId()).isEmpty());
   }finally{release.countDown();life.forgetPending(dispatch);}
  }
 }
 @Test void compositeOwnershipPurposeAndMetadataConstraintsRollbackWithoutChangingVerifiedSource()throws Exception{
  var clock=new MutableClock();assertTrue(grants(clock).certify(OWNER,ROOT,"preference",EnumSet.allOf(com.jellyai.evidence.RecallGrants.Purpose.class)));
  try(var c=db();var statement=c.createStatement()){c.setAutoCommit(false);var point=c.setSavepoint();assertEquals("23514",assertThrows(SQLException.class,()->statement.execute("UPDATE recall_grant SET purpose='HISTORY_VIEW'")).getSQLState());c.rollback(point);point=c.setSavepoint();assertEquals("23503",assertThrows(SQLException.class,()->statement.execute("UPDATE recall_attestation SET source_id='99999999-0000-4000-8000-000000000001'")).getSQLState());c.rollback(point);long before=Long.parseLong(scalar("SELECT content_revision FROM message WHERE id='"+MESSAGE+"'"));statement.execute("UPDATE message SET content='Changed only inside rollback' WHERE id='"+MESSAGE+"'");c.rollback();assertEquals(Long.toString(before),scalar("SELECT content_revision FROM message WHERE id='"+MESSAGE+"'"));}
 }

 @Test void databaseBindingCannotPointAtAnotherAttemptReservation()throws Exception{
  var clock=new MutableClock();var first=ready(clock);var result=handedOff(first,clock);assertTrue(first.lifecycle().finish(first.dispatch(),result,1));var receipt=store(clock).accept(OWNER,UUID.randomUUID(),"How should you explain code to me?").receipt();var life=lifecycle(clock);var second=life.prepareWorker(life.claim(receipt.attemptId()).orElseThrow()).orElseThrow();
  sql("DELETE FROM attempt_context_binding WHERE attempt_id='"+first.dispatch().claim().attemptId()+"'");
  try(var c=db();var statement=c.createStatement()){c.setAutoCommit(false);var failure=assertThrows(SQLException.class,()->statement.execute("UPDATE attempt_context_binding SET reservation_id='"+first.dispatch().reservationId()+"' WHERE attempt_id='"+second.claim().attemptId()+"'"),"A globally valid reservation belonging to another attempt cannot satisfy this binding");assertEquals("23503",failure.getSQLState());c.rollback();}
 }

 @Test void doesNotCreateAttestationIfRawAuthorizationExpiresDuringVerification()throws Exception{
  var clock=new MutableClock();sql("UPDATE evidence SET observed_at='"+clock.instant().minus(Duration.ofDays(30)).plusSeconds(1)+"'");var fired=new java.util.concurrent.atomic.AtomicBoolean();var ds=observeSql((q,after)->{if(after&&q.startsWith("SELECT content FROM message")&&fired.compareAndSet(false,true))clock.advance(1);});var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var p=new com.jellyai.account.OwnerPolicies(j);var grants=new com.jellyai.evidence.RecallGrants(j,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),p,new com.jellyai.account.OwnerFence(),clock);
  assertFalse(grants.certify(OWNER,ROOT,"preference",EnumSet.allOf(com.jellyai.evidence.RecallGrants.Purpose.class)),"A completed exact-byte check cannot establish a new grant after its authorized raw window closes");assertTrue(fired.get());assertEquals("0",scalar("SELECT count(*) FROM recall_attestation"));assertEquals("0",scalar("SELECT count(*) FROM recall_grant"));assertEquals("1",scalar("SELECT epoch FROM settings"));
 }
}
