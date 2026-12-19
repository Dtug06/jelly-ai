package com.jellyai;

import com.jellyai.account.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class PrivacyRestoreTest {
    @TempDir Path storage;
    final OwnerFence fence=new OwnerFence();

    @BeforeAll static void setup() throws Exception { fixture(); sql("UPDATE timeline SET next_seq=2"); snapshot(false,"seed"); }
    @BeforeEach void reset() throws Exception { snapshot(true,"seed"); }

    static PrivacyRecovery open(Path root,OwnerFence gate,Consumer<String> hook) {
        var ds=new DriverManagerDataSource(System.getenv("JELLY_TEST_DB_URL"),
                System.getenv("JELLY_TEST_DB_USER"),System.getenv("JELLY_TEST_DB_PASSWORD"));
        return new PrivacyRecovery(ds,gate,root.resolve("journal"),root.resolve("watermark"),hook);
    }

    public static void main(String[] args) {
        var service=open(Path.of(args[0]),new OwnerFence(),phase->{
            if(phase.equals(args[2])) Runtime.getRuntime().halt(71);
        });
        service.recover();
        service.forget(OWNER,UUID.fromString(args[1]),ROOT);
        Runtime.getRuntime().halt(72);
    }

    int crash(UUID key,String point) throws Exception {
        var child=new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java").toString(),
            "-cp",System.getProperty("surefire.test.class.path",System.getProperty("java.class.path")),
            PrivacyRestoreTest.class.getName(),storage.toString(),key.toString(),point).inheritIO().start();
        try {
            assertTrue(child.waitFor(45,TimeUnit.SECONDS));
            return child.exitValue();
        } finally { if(child.isAlive())child.destroyForcibly(); }
    }

    static void snapshot(boolean restore,String slot) throws Exception {
        String name=url.substring(url.lastIndexOf('/')+1);
        assertTrue(name.matches("jelly_fixture_[a-f0-9]{32}"));
        String id=System.getenv("JELLY_TEST_FIXTURE_ID");
        var inspect=new ProcessBuilder("docker","ps","--no-trunc","-q","--filter",
            "label=com.jellyai.fixture-id="+UUID.fromString(id),"--filter","name=^/jelly-s1-03-verify$").start();
        String current=new String(inspect.getInputStream().readAllBytes()).trim();
        assertEquals(0,inspect.waitFor());
        assertTrue(current.matches("[0-9a-f]{64}"));
        var cmd=new ArrayList<>(List.of("docker","exec",current,restore?"pg_restore":"pg_dump",
            "-U","postgres","-d",name));
        if(restore)cmd.addAll(List.of("--clean","--exit-on-error","--single-transaction","/tmp/"+slot+".dump"));
        else cmd.addAll(List.of("-Fc","-f","/tmp/"+slot+".dump"));
        assertEquals(0,new ProcessBuilder(cmd).inheritIO().start().waitFor());
    }

    @Test void restoreOlderSnapshot() throws Exception {
        var service=open(storage,fence,p->{});
        service.initialize();
        snapshot(false,"older");
        sql("UPDATE settings SET version=version+10");
        var request=UUID.randomUUID();
        int exit=crash(request,"INTENT");
        assertTrue(exit==71 || exit==72,"child must reach the operation");
        snapshot(true,"older");
        assertEquals("1",scalar("SELECT version FROM settings"));
        assertEquals("ACTIVE",scalar("SELECT state FROM evidence"));
        var restarted=open(storage,new OwnerFence(),p->{});
        restarted.recover();
        assertEquals("SUPPRESSED",scalar("SELECT state FROM evidence"),"restore must enforce independent obligation");
        assertEquals(71,exit);
        String epoch=scalar("SELECT epoch FROM settings");
        restarted.forget(OWNER,request,ROOT);
        assertEquals(epoch,scalar("SELECT epoch FROM settings"));
    }

    com.jellyai.conversation.Timelines history(OwnerFence gate){
        return new com.jellyai.conversation.Timelines(org.springframework.jdbc.core.simple.JdbcClient.create(
            new S104PostgresTest().ds()),gate);
    }

    com.jellyai.conversation.ConversationStore chat(OwnerFence gate){
        var ds=new S104PostgresTest().ds();
        var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);
        var policies=new OwnerPolicies(j);
        var clock=new MutableClock();
        return new com.jellyai.conversation.ConversationStore(j,
            new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),policies,
            new com.jellyai.evidence.UserEvidence(j,policies),new com.jellyai.context.SyntheticContext(clock),clock,gate);
    }

    @Test void pendingHistory() {
        var history=history(fence);
        var service=open(storage,fence,p->{
            if(p.equals("INTENT")||p.equals("COMMIT")||p.equals("ACK"))
                assertThrows(IllegalStateException.class,()->history.history(OWNER,10,null));
        });
        service.initialize();
        service.forget(OWNER,UUID.randomUUID(),ROOT);
        assertDoesNotThrow(()->history.history(OWNER,10,null));
    }

    @Test void pendingMutation(){
        var store=chat(fence);
        var service=open(storage,fence,p->{
            if(p.equals("ARMED"))assertThrows(IllegalStateException.class,
                ()->store.accept(OWNER,UUID.randomUUID(),DerivedSupportTest.RAW));
        });
        service.initialize();
        service.forget(OWNER,UUID.randomUUID(),ROOT);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"BEFORE_COMMIT","COMMIT","ACK","BEFORE_FINAL","FINAL"})
    void crashWindows(String point) throws Exception {
        var service=open(storage,fence,p->{});
        service.initialize();
        var key=UUID.randomUUID();
        assertEquals(71,crash(key,point));
        var next=new OwnerFence();
        var restarted=open(storage,next,p->{});
        assertThrows(IllegalStateException.class,()->next.withOwner(OWNER,()->true));
        restarted.recover();
        restarted.forget(OWNER,key,ROOT);
        assertEquals("EFFECTIVE",scalar("SELECT status FROM privacy_receipt"));
        assertEquals("2",scalar("SELECT epoch FROM settings"));
        assertEquals("SUPPRESSED",scalar("SELECT state FROM evidence"));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"missing","stale","watermark","unreadable"})
    void unverified(String damage) throws Exception {
        var service=open(storage,fence,p->{});
        service.initialize();
        Path log=storage.resolve("journal"),head=storage.resolve("watermark");
        String old=Files.readString(log),older=Files.readString(head);
        service.forget(OWNER,UUID.randomUUID(),ROOT);
        switch(damage){
            case "missing" -> Files.delete(log);
            case "stale" -> Files.writeString(log,old);
            case "watermark" -> Files.writeString(head,older);
            case "unreadable" -> {Files.delete(head);Files.createDirectory(head);}
        }
        var next=new OwnerFence();
        var restarted=open(storage,next,p->{});
        assertThrows(IllegalStateException.class,restarted::recover);
        assertThrows(IllegalStateException.class,()->history(next).history(OWNER,10,null));
    }

    UUID shared() throws Exception {
        new S104PostgresTest().blockA(new MutableClock());
        UUID id=UUID.fromString(scalar("SELECT id FROM memory_block"));
        sql("""
            BEGIN;
            UPDATE memory_document SET title='Learning',aliases='["Guides"]';
            INSERT INTO memory_document(id,owner,document_key,title)
                SELECT gen_random_uuid(),owner,NULL,'Examples' FROM settings;
            INSERT INTO memory_block(id,owner,document_id,job_id,source_id,text,observed_at,created_at,creation_plan)
                SELECT gen_random_uuid(),b.owner,d.id,b.job_id,b.source_id,b.text,b.observed_at,now(),gen_random_uuid()
                FROM memory_block b JOIN memory_document d ON d.owner=b.owner AND d.document_key IS NULL;
            INSERT INTO memory_block_source SELECT owner,id,source_id FROM memory_block WHERE creation_plan IS NOT NULL;
            INSERT INTO memory_plan_root SELECT owner,creation_plan,id,version,source_id,1,1,1
                FROM memory_block WHERE creation_plan IS NOT NULL;
            COMMIT;
            """);
        return id;
    }

    @Test void removeOnlySelected() throws Exception {
        var service=open(storage,fence,p->{});
        service.initialize();
        var block=shared();
        var preview=service.preview(OWNER,PrivacyRecovery.Action.REMOVE,block,1);
        assertEquals(List.of(block),preview.blocks());
        var key=UUID.randomUUID();
        var result=service.apply(OWNER,key,preview.id());
        assertEquals("EFFECTIVE",result.status());
        assertEquals(result,service.apply(OWNER,key,preview.id()));
        assertEquals("1",scalar("SELECT count(*) FROM memory_block WHERE state='ACTIVE'"));
        assertEquals("ACTIVE|true",scalar("SELECT state||'|'||synthesis_excluded FROM evidence"));
        assertEquals("Memory|[]|true",scalar("SELECT title||'|'||aliases||'|'||archived FROM memory_document WHERE title<>'Examples'"));
    }

    @Test void forgetBoth() throws Exception {
        var service=open(storage,fence,p->{});
        service.initialize();
        shared();
        var preview=service.preview(OWNER,PrivacyRecovery.Action.FORGET,ROOT,1);
        assertEquals(2,preview.blocks().size());
        service.apply(OWNER,UUID.randomUUID(),preview.id());
        assertEquals("2",scalar("SELECT count(*) FROM memory_block WHERE state='SUPPRESSED'"));
        assertEquals(DerivedSupportTest.RAW,scalar("SELECT content FROM message"));
        assertEquals("2",scalar("SELECT count(*) FROM memory_document WHERE archived AND aliases='[]'"));
    }

    @Test void deletionAndPurge() throws Exception {
        var service=open(storage,fence,p->{});
        service.initialize();
        shared();
        var preview=service.preview(OWNER,PrivacyRecovery.Action.DELETE_HISTORY,ROOT,1);
        var key=UUID.randomUUID();
        assertEquals("PENDING",service.apply(OWNER,key,preview.id()).purge());
        assertEquals("false",scalar("SELECT metadata_visible::text FROM evidence"));
        service.purge(OWNER,key);
        service.purge(OWNER,key);
        assertEquals("VERIFIED",service.receipt(OWNER,key).purge());
        assertEquals("PURGED",scalar("SELECT state FROM evidence"));
        assertEquals("",scalar("SELECT content FROM message"));
        assertEquals("0",scalar("SELECT count(*) FROM memory_block WHERE text<>''"));
    }

    @Test void staleScope() throws Exception {
        var service=open(storage,fence,p->{});
        service.initialize();
        var block=shared();
        var preview=service.preview(OWNER,PrivacyRecovery.Action.FORGET,ROOT,1);
        sql("UPDATE memory_block SET version=version+1 WHERE id='"+block+"'");
        assertThrows(IllegalStateException.class,()->service.apply(OWNER,UUID.randomUUID(),preview.id()));
        assertEquals("ACTIVE",scalar("SELECT state FROM evidence"));
        assertEquals("0",scalar("SELECT count(*) FROM privacy_receipt"));
    }

    UUID explicitSensitive() throws Exception {
        var clock=new MutableClock();
        var base=new S104PostgresTest();
        var policy=FixturePolicy.open(base.ds(),fence,clock);
        sql("UPDATE message SET content='"+PolicyConsentTest.A+"';UPDATE settings SET recall_enabled=true");
        assertTrue(policy.attest(ROOT,"S201-A"));
        policy.apply(UUID.randomUUID(),PolicyActions.Action.GRANT,null,new PolicyActions.Target(ROOT,0,0));
        policy.select(UUID.randomUUID(),ROOT,1).orElseThrow();
        var ds=base.ds();
        var jdbc=org.springframework.jdbc.core.simple.JdbcClient.create(ds);
        new com.jellyai.memory.MemoryEngine(jdbc,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),
            new OwnerPolicies(jdbc),fence,new com.jellyai.memory.SyntheticMemoryFixtures(""),
            new com.jellyai.gateway.OfflineMemory("success"),clock).tick();
        return UUID.fromString(scalar("SELECT id FROM memory_block"));
    }

    int recalled(){
        return new S104PostgresTest().compose(new MutableClock(),UUID.randomUUID(),PolicyConsentTest.QUERY).units().size();
    }

    @Test void independentAllowWithdraw() throws Exception {
        var service=open(storage,fence,p->{});
        service.initialize();
        var block=explicitSensitive();
        assertEquals(0,recalled());
        var p=service.preview(OWNER,PrivacyRecovery.Action.ALLOW,block,1);
        var key=UUID.randomUUID();
        assertEquals("EFFECTIVE",assertDoesNotThrow(()->service.apply(OWNER,key,p.id()),"eligible block Allow").status());
        assertEquals(1,recalled());
        var off=service.preview(OWNER,PrivacyRecovery.Action.WITHDRAW,block,1);
        assertThrows(IllegalStateException.class,()->service.apply(UUID.randomUUID(),UUID.randomUUID(),off.id()));
        service.apply(OWNER,UUID.randomUUID(),off.id());
        assertEquals(0,recalled());
        assertEquals("EFFECTIVE",service.apply(OWNER,key,p.id()).status());
        assertEquals(0,recalled());
        assertEquals("ACTIVE",scalar("SELECT state FROM memory_block"));
    }

    @Test void revokeAndRegrant() throws Exception {
        var service=open(storage,fence,p->{});
        service.initialize();
        var block=explicitSensitive();
        var p=service.preview(OWNER,PrivacyRecovery.Action.ALLOW,block,1);
        assertDoesNotThrow(()->service.apply(OWNER,UUID.randomUUID(),p.id()),"eligible block Allow");
        assertEquals(1,recalled());
        var revoke=service.preview(OWNER,PrivacyRecovery.Action.REVOKE,ROOT,1);
        service.apply(OWNER,UUID.randomUUID(),revoke.id());
        assertEquals(0,recalled());
        assertEquals("REVOKED|true",scalar("SELECT decision||'|'||retry_blocked FROM durable_memory_consent"));
        var policy=FixturePolicy.open(new S104PostgresTest().ds(),fence,new MutableClock());
        policy.apply(UUID.randomUUID(),PolicyActions.Action.GRANT,null,new PolicyActions.Target(ROOT,2,0));
        open(storage,new OwnerFence(),x->{}).recover();
        assertEquals(0,recalled());
    }

    @Test void freshnessBeforeServe() throws Exception {
        var service=open(storage,fence,p->{});
        service.initialize();
        Files.delete(storage.resolve("watermark"));
        assertThrows(IllegalStateException.class,()->history(fence).history(OWNER,10,null));
    }

    @Test void resumePurgeAfterRestore() throws Exception {
        var service=open(storage,fence,p->{});
        service.initialize();
        shared();
        snapshot(false,"older");
        var key=UUID.randomUUID();
        var preview=service.preview(OWNER,PrivacyRecovery.Action.DELETE_HISTORY,ROOT,1);
        service.apply(OWNER,key,preview.id());
        service.purge(OWNER,key);
        snapshot(true,"older");
        var next=open(storage,new OwnerFence(),p->{});
        next.recover();
        assertEquals("VERIFIED",next.receipt(OWNER,key).purge());
        assertEquals("",scalar("SELECT content FROM message"));
        assertEquals("PURGED",scalar("SELECT state FROM evidence"));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans={true,false})
    void dispatchAndPublication(boolean started) throws Exception {
        var base=new S104PostgresTest();
        var clock=new MutableClock();
        var ds=base.ds();
        var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);
        var policies=new OwnerPolicies(j);
        var lifecycle=new com.jellyai.conversation.AttemptLifecycle(j,
            new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),policies,
            new com.jellyai.evidence.UserEvidence(j,policies),new com.jellyai.context.SyntheticContext(clock),clock,fence);
        var id=chat(fence).accept(OWNER,UUID.randomUUID(),DerivedSupportTest.QUERY).receipt().attemptId();
        var dispatch=lifecycle.prepareWorker(lifecycle.claim(id).orElseThrow()).orElseThrow();
        var calls=new java.util.concurrent.atomic.AtomicInteger();
        var task=new java.util.concurrent.FutureTask<>(()->{
            calls.incrementAndGet();
            return new com.jellyai.gateway.OfflineGateway(clock,"success",0)
                .generate(dispatch.envelope(),dispatch.deadline(),()->false);
        });
        if(started)assertTrue(lifecycle.initiate(dispatch,task));
        var result=started?task.get(5,TimeUnit.SECONDS):null;
        var service=open(storage,fence,p->{
            if(p.equals("INTENT")){
                if(started)assertThrows(IllegalStateException.class,()->lifecycle.finish(dispatch,result,1));
                else assertThrows(IllegalStateException.class,()->lifecycle.initiate(dispatch,task));
            }
        });
        service.initialize();
        service.forget(OWNER,UUID.randomUUID(),ROOT);
        if(started)assertFalse(lifecycle.finish(dispatch,result,1));
        else assertFalse(lifecycle.initiate(dispatch,task));
        assertEquals(started?1:0,calls.get());
        assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
    }

    @Test void withdrawalSurvivesRestore() throws Exception {
        var service=open(storage,fence,p->{});
        service.initialize();
        var block=explicitSensitive();
        var on=service.preview(OWNER,PrivacyRecovery.Action.ALLOW,block,1);
        service.apply(OWNER,UUID.randomUUID(),on.id());
        assertEquals(1,recalled());
        snapshot(false,"granted");
        var off=service.preview(OWNER,PrivacyRecovery.Action.WITHDRAW,block,1);
        service.apply(OWNER,UUID.randomUUID(),off.id());
        snapshot(true,"granted");
        var next=new OwnerFence();
        var config=new org.springframework.mock.env.MockEnvironment()
            .withProperty("jelly.privacy.journal",storage.resolve("journal").toString())
            .withProperty("jelly.privacy.watermark",storage.resolve("watermark").toString());
        new PrivacyStartup(new S104PostgresTest().ds(),next,config).afterSingletonsInstantiated();
        assertEquals(0,recalled());
        assertDoesNotThrow(()->next.withOwner(OWNER,()->true));
    }

    @Test void historyAfterForgetThenDelete() throws Exception {
        var service=open(storage,fence,p->{});
        service.initialize();
        var sent=chat(fence).accept(OWNER,UUID.randomUUID(),DerivedSupportTest.RAW).receipt();
        var root=UUID.fromString(scalar("SELECT id FROM evidence WHERE message_id='"+sent.userMessageId()+"'"));
        service.forget(OWNER,UUID.randomUUID(),root);
        assertTrue(history(fence).history(OWNER,10,null).items().stream().anyMatch(m->m.id().equals(sent.userMessageId())));
        var preview=assertDoesNotThrow(()->service.preview(OWNER,PrivacyRecovery.Action.DELETE_HISTORY,root,2));
        var key=UUID.randomUUID();
        service.apply(OWNER,key,preview.id());
        assertTrue(history(fence).history(OWNER,10,null).items().stream().noneMatch(m->m.id().equals(sent.userMessageId())));
        service.purge(OWNER,key);
        assertEquals(DerivedSupportTest.RAW,scalar("SELECT content FROM message WHERE id='"+MESSAGE+"'"));
    }

    @Test void pendingReceiptIsMinimal() throws Exception {
        var key=UUID.randomUUID();
        var ref=new java.util.concurrent.atomic.AtomicReference<PrivacyRecovery>();
        var service=open(storage,fence,p->{
            if(p.equals("COMMIT")){
                assertEquals("PENDING",ref.get().receipt(OWNER,key).status());
                assertThrows(IllegalStateException.class,()->ref.get().receipt(UUID.randomUUID(),key));
            }
        });
        ref.set(service);
        service.initialize();
        service.forget(OWNER,key,ROOT);
        assertEquals("EFFECTIVE",service.receipt(OWNER,key).status());
        var text=Files.readString(storage.resolve("journal"));
        assertFalse(text.contains(DerivedSupportTest.RAW));
        assertFalse(text.contains("Synthetic owner"));
    }

    @Test void siblingPermissionIsIndependent() throws Exception {
        var service=open(storage,fence,p->{});
        service.initialize();
        var first=shared();
        var base=new S104PostgresTest();
        var clock=new MutableClock();
        assertTrue(base.grants(clock).certify(OWNER,ROOT,"preference",
            Set.of(com.jellyai.evidence.RecallGrants.Purpose.RECENT_RECALL)));
        sql("UPDATE settings SET recall_enabled=true");
        var on=service.preview(OWNER,PrivacyRecovery.Action.ALLOW,first,1);
        service.apply(OWNER,UUID.randomUUID(),on.id());
        clock.advance(31*86400);
        var units=base.compose(clock,UUID.randomUUID(),DerivedSupportTest.QUERY).units();
        assertEquals(1,units.size());
        assertEquals(first,units.getFirst().block());
        sql("UPDATE memory_block SET version=version+1 WHERE id='"+first+"'");
        assertTrue(base.compose(clock,UUID.randomUUID(),DerivedSupportTest.QUERY).units().isEmpty());
    }

    private PolicyActions actions(){
        return FixturePolicy.open(new S104PostgresTest().ds(),fence,new MutableClock());
    }
    private PrivacyRecovery enrolled() {
        var service=open(storage,fence,p->{});
        service.initialize();
        return service;
    }
    private PrivacyRecovery restored() throws Exception {
        snapshot(true,"old");
        var service=open(storage,new OwnerFence(),p->{});
        service.recover();
        return service;
    }
    @Test void settingsOffSurvivesRestore() throws Exception {
        enrolled();
        sql("UPDATE settings SET auto_enabled=true,recall_enabled=true");
        snapshot(false,"old");
        var key=UUID.randomUUID();
        var receipt=actions().settings(key,1,false,false).orElseThrow();
        assertEquals(receipt,actions().settings(key,1,false,false).orElseThrow());
        restored();
        assertEquals("false|false",scalar("SELECT auto_enabled||'|'||recall_enabled FROM settings"));
    }
    @Test void denySurvivesRestore() throws Exception {
        enrolled();
        explicitSensitive();
        snapshot(false,"old");
        actions().apply(UUID.randomUUID(),PolicyActions.Action.DENY,null,new PolicyActions.Target(ROOT,1,0));
        restored();
        assertEquals("DENIED|true",scalar("SELECT decision||'|'||retry_blocked FROM durable_memory_consent"));
        assertEquals(0,recalled());
    }
    @Test void editExclusionSurvivesRestore() throws Exception {
        enrolled();
        var block=shared();
        snapshot(false,"old");
        actions().edit(UUID.randomUUID(),block,1,DerivedSupportTest.SWITCH).orElseThrow();
        assertFalse(Files.readString(storage.resolve("journal")).contains(DerivedSupportTest.SWITCH));
        restored();
        assertEquals("true",scalar("SELECT synthesis_excluded::text FROM evidence WHERE id='"+ROOT+"'"));
        assertEquals("SUPPRESSED",scalar("SELECT state FROM memory_block WHERE id='"+block+"'"));
        assertEquals("1",scalar("SELECT count(*) FROM memory_block WHERE state='ACTIVE'"));
    }

    private com.jellyai.conversation.AttemptLifecycle lifecycle(OwnerFence gate) {
        var ds=new S104PostgresTest().ds();
        var j=org.springframework.jdbc.core.simple.JdbcClient.create(ds);
        var policies=new OwnerPolicies(j);
        var clock=new MutableClock();
        return new com.jellyai.conversation.AttemptLifecycle(j,
            new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),policies,
            new com.jellyai.evidence.UserEvidence(j,policies),new com.jellyai.context.SyntheticContext(clock),clock,gate);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans={true,false})
    void formerRoot(boolean delete) throws Exception {
        var service=enrolled();
        UUID block=explicitSensitive();
        var on=service.preview(OWNER,PrivacyRecovery.Action.ALLOW,block,1);
        service.apply(OWNER,UUID.randomUUID(),on.id());
        var client=UUID.randomUUID();
        var sent=chat(fence).accept(OWNER,client,PolicyConsentTest.QUERY).receipt();
        var life=lifecycle(fence);
        var dispatch=life.prepareWorker(life.claim(sent.attemptId()).orElseThrow()).orElseThrow();
        var task=new java.util.concurrent.FutureTask<>(()->new com.jellyai.gateway.OfflineGateway(
            new MutableClock(),"recall-proof",0).generate(dispatch.envelope(),dispatch.deadline(),()->false));
        assertTrue(life.initiate(dispatch,task));
        var result=task.get(5,TimeUnit.SECONDS);
        assertTrue(result.text().contains("DERIVED_RECALL"));
        assertTrue(life.finish(dispatch,result,1));
        assertEquals(result.text(),chat(fence).snapshot(OWNER,sent.attemptId()).message().text());
        actions().edit(UUID.randomUUID(),block,1,DerivedSupportTest.SWITCH).orElseThrow();
        assertEquals("0",scalar("SELECT count(*) FROM memory_support WHERE source_id='"+ROOT+"'"));
        var p=service.preview(OWNER,delete?PrivacyRecovery.Action.DELETE_HISTORY:PrivacyRecovery.Action.FORGET,ROOT,1);
        assertTrue(p.attempts().contains(sent.attemptId()),"historical direct root must survive support replacement");
        var key=UUID.randomUUID();
        service.apply(OWNER,key,p.id());
        assertThrows(com.jellyai.conversation.ConversationFault.class,()->chat(fence).snapshot(OWNER,sent.attemptId()));
        assertThrows(com.jellyai.conversation.ConversationFault.class,()->chat(fence).accept(OWNER,client,PolicyConsentTest.QUERY));
        assertTrue(history(fence).history(OWNER,10,null).items().stream().noneMatch(m->m.text().equals(result.text())));
        if(delete){
            service.purge(OWNER,key);
            assertEquals("",scalar("SELECT content FROM message WHERE attempt_id='"+sent.attemptId()+"'"));
        }
        assertEquals(PolicyConsentTest.QUERY,scalar("SELECT content FROM message WHERE id='"+sent.userMessageId()+"'"));
        assertEquals(DerivedSupportTest.SWITCH,scalar("SELECT text FROM memory_block WHERE id='"+block+"'"));
    }

    @Test void unfinishedRetry() throws Exception {
        var once=new java.util.concurrent.atomic.AtomicBoolean(true);
        var service=open(storage,fence,p->{
            if(p.equals("INTENT")&&once.getAndSet(false))throw new IllegalStateException("lost ack");
        });
        service.initialize();
        var preview=service.preview(OWNER,PrivacyRecovery.Action.FORGET,ROOT,1);
        var key=UUID.randomUUID();
        assertEquals("lost ack",assertThrows(IllegalStateException.class,()->service.apply(OWNER,key,preview.id())).getMessage());
        assertEquals("PENDING",service.receipt(OWNER,key).status());
        assertThrows(IllegalStateException.class,()->service.apply(OWNER,UUID.randomUUID(),preview.id()));
        assertThrows(IllegalStateException.class,()->service.apply(OWNER,key,preview.id()),"must explicitly block until recovery");
        service.recover();
        assertEquals("EFFECTIVE",service.apply(OWNER,key,preview.id()).status());
        assertEquals("2",scalar("SELECT epoch FROM settings"));
        assertEquals("1",scalar("SELECT count(*) FROM privacy_receipt"));
        assertEquals(3,Files.readAllLines(storage.resolve("journal")).size());
    }

    private void readFlags(OwnerFence gate){
        var j=org.springframework.jdbc.core.simple.JdbcClient.create(new S104PostgresTest().ds());
        new MemorySettingsApi(new OwnerPolicies(j),gate).flags(
            new org.springframework.security.authentication.TestingAuthenticationToken(OWNER,null));
    }

    @Test void committedThenOlderRestore() throws Exception {
        enrolled();
        var next=new OwnerFence();
        var life=lifecycle(next);
        var id=chat(fence).accept(OWNER,UUID.randomUUID(),DerivedSupportTest.QUERY).receipt().attemptId();
        var dispatch=life.prepareWorker(life.claim(id).orElseThrow()).orElseThrow();
        snapshot(false,"beforecommit");
        var key=UUID.randomUUID();
        assertEquals(71,crash(key,"COMMIT"));
        assertEquals("MANIFEST_PENDING",scalar("SELECT status FROM privacy_receipt"));
        assertEquals(2,Files.readAllLines(storage.resolve("journal")).size());
        snapshot(true,"beforecommit");
        assertEquals("0",scalar("SELECT count(*) FROM privacy_receipt"));
        assertEquals("ACTIVE",scalar("SELECT state FROM evidence WHERE id='"+ROOT+"'"));
        var calls=new java.util.concurrent.atomic.AtomicInteger();
        var task=new java.util.concurrent.FutureTask<>(()->calls.incrementAndGet());
        var restart=open(storage,next,p->{
            if(p.equals("COMMIT")){
                assertThrows(IllegalStateException.class,()->history(next).history(OWNER,10,null));
                assertThrows(IllegalStateException.class,()->life.initiate(dispatch,task));
                assertThrows(IllegalStateException.class,()->life.finish(dispatch,null,1));
                assertThrows(IllegalStateException.class,()->readFlags(next));
            }
        });
        restart.recover();
        assertEquals(0,calls.get());
        assertEquals("SUPPRESSED",scalar("SELECT state FROM evidence WHERE id='"+ROOT+"'"));
        assertEquals("EFFECTIVE",restart.receipt(OWNER,key).status());
        assertDoesNotThrow(()->readFlags(next));
    }

    @Test void beforeIntent() throws Exception {
        enrolled();
        assertEquals(71,crash(UUID.randomUUID(),"ARMED"));
        var next=open(storage,new OwnerFence(),p->{});
        next.recover();
        assertEquals(1,Files.readAllLines(storage.resolve("journal")).size());
        assertEquals("ACTIVE",scalar("SELECT state FROM evidence"));
        assertEquals("0",scalar("SELECT count(*) FROM privacy_receipt"));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans={true,false})
    void supersededAllow(boolean atPreview) throws Exception {
        var service=enrolled();
        var block=shared();
        var base=new S104PostgresTest();
        assertTrue(base.grants(new MutableClock()).certify(OWNER,ROOT,"preference",
            Set.of(com.jellyai.evidence.RecallGrants.Purpose.RECENT_RECALL)));
        sql("UPDATE settings SET recall_enabled=false");
        var p=service.preview(OWNER,PrivacyRecovery.Action.ALLOW,block,1);
        sql("INSERT INTO memory_order_change SELECT owner,'"+block+"',1,source_id,id,now(),false FROM memory_block WHERE id<>'"+block+"'");
        if(atPreview)assertThrows(IllegalStateException.class,()->service.preview(OWNER,PrivacyRecovery.Action.ALLOW,block,1));
        else assertThrows(IllegalStateException.class,()->service.apply(OWNER,UUID.randomUUID(),p.id()));
        assertEquals("0",scalar("SELECT count(*) FROM block_allow_receipt"));
    }

    @Test void detachedFixtureCannotBypassEnrollment() throws Exception {
        enrolled();
        sql("UPDATE settings SET auto_enabled=true,recall_enabled=true");
        var detached=FixturePolicy.open(new S104PostgresTest().ds(),new OwnerFence(),new MutableClock());
        assertThrows(IllegalStateException.class,()->detached.settings(UUID.randomUUID(),1,false,false));
        assertEquals("1",scalar("SELECT version FROM settings"));
    }

    @Test void invalidCasNeverArms() throws Exception {
        enrolled();
        var block=explicitSensitive();
        var policy=actions();
        assertThrows(IllegalStateException.class,()->policy.edit(UUID.randomUUID(),block,2,DerivedSupportTest.RAW));
        assertThrows(IllegalStateException.class,()->policy.settings(UUID.randomUUID(),3,false,false));
        assertThrows(IllegalStateException.class,()->policy.apply(UUID.randomUUID(),PolicyActions.Action.DENY,null,
            new PolicyActions.Target(ROOT,2,0)));
        assertEquals(1,Files.readAllLines(storage.resolve("journal")).size());
        assertEquals("GRANTED",scalar("SELECT decision FROM durable_memory_consent"));
        assertDoesNotThrow(()->readFlags(fence));
    }

    @Test void committedThenOlderPublication() throws Exception {
        enrolled();
        var next=new OwnerFence();
        var life=lifecycle(next);
        var id=chat(fence).accept(OWNER,UUID.randomUUID(),DerivedSupportTest.QUERY).receipt().attemptId();
        var dispatch=life.prepareWorker(life.claim(id).orElseThrow()).orElseThrow();
        var task=new java.util.concurrent.FutureTask<>(()->new com.jellyai.gateway.OfflineGateway(
            new MutableClock(),"success",0).generate(dispatch.envelope(),dispatch.deadline(),()->false));
        assertTrue(life.initiate(dispatch,task));
        var result=task.get(5,TimeUnit.SECONDS);
        assertEquals(com.jellyai.gateway.ModelGateway.Kind.COMPLETE,result.kind());
        snapshot(false,"pendingoutput");
        assertEquals(71,crash(UUID.randomUUID(),"COMMIT"));
        assertEquals("MANIFEST_PENDING",scalar("SELECT status FROM privacy_receipt"));
        snapshot(true,"pendingoutput");
        var checked=new java.util.concurrent.atomic.AtomicBoolean();
        var service=open(storage,next,p->{
            if(p.equals("COMMIT")){
                assertThrows(IllegalStateException.class,()->life.finish(dispatch,result,1));
                checked.set(true);
            }
        });
        service.recover();
        assertTrue(checked.get());
        assertFalse(life.finish(dispatch,result,1));
        assertEquals("0",scalar("SELECT count(*) FROM message WHERE role='ASSISTANT'"));
        assertEquals("SETTLED_KNOWN",scalar("SELECT reservation_state FROM attempt WHERE id='"+id+"'"));
    }

    @Test void staleAttestationNeverAllowed() throws Exception {
        var service=enrolled();
        var block=explicitSensitive();
        sql("UPDATE settings SET recall_enabled=false");
        var valid=service.preview(OWNER,PrivacyRecovery.Action.ALLOW,block,1);
        sql("UPDATE message SET content='different' WHERE id='"+MESSAGE+"'");
        assertThrows(IllegalStateException.class,()->service.preview(OWNER,PrivacyRecovery.Action.ALLOW,block,1));
        assertThrows(IllegalStateException.class,()->service.apply(OWNER,UUID.randomUUID(),valid.id()));
        assertEquals("0",scalar("SELECT count(*) FROM block_allow_receipt"));
    }
}
