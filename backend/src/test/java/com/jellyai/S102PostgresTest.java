package com.jellyai;

import java.sql.*;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL", matches=".+")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class S102PostgresTest {
    static String url, user, password;
    static Connection db() throws SQLException { return DriverManager.getConnection(url,user,password); }
    static String scalar(String sql) throws SQLException {
        try(var c=db();var s=c.createStatement();var r=s.executeQuery(sql)){r.next();return r.getString(1);}
    }
    @BeforeAll static void verifyActualFixture() throws Exception {
        var process=new ProcessBuilder("node","src/test/s1-02-fixture-check.mjs").inheritIO().start();
        assertEquals(0,process.waitFor(),"Actual Docker/empty tmpfs preflight must pass before SQL writes");
        url=System.getenv("JELLY_TEST_DB_URL");user=System.getenv("JELLY_TEST_DB_USER");password=System.getenv("JELLY_TEST_DB_PASSWORD");
        Flyway.configure().dataSource(url,user,password).target("1").load().migrate();
        try(var c=db();var s=c.createStatement()){
            s.execute("INSERT INTO account VALUES ('10000000-0000-4000-8000-000000000001','fixture-owner','Synthetic owner','fixture-hash','ACTIVE')");
            s.execute("INSERT INTO settings(owner) SELECT id FROM account");
            s.execute("INSERT INTO timeline VALUES ('20000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000001',1)");
        }
    }
    @Test @Order(1) void upgradesSeededV1WithoutDataLoss() throws Exception {
        Flyway.configure().dataSource(url,user,password).load().migrate();
        assertEquals("1",scalar("SELECT count(*) FROM information_schema.columns WHERE table_name='settings' AND column_name='timezone'"),"V2 must add approved defaults to the seeded V1 settings");
        assertEquals("7",scalar("SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_name IN ('turn','message','attempt','evidence','attempt_evidence','usage_day','settings')"));
        assertEquals("Asia/Ho_Chi_Minh|vi-VN|false|false|1|1",scalar("SELECT timezone||'|'||locale||'|'||auto_enabled||'|'||recall_enabled||'|'||epoch||'|'||next_source_seq FROM settings"));
        assertEquals("fixture-hash|1",scalar("SELECT a.credential_hash||'|'||t.next_seq FROM account a JOIN timeline t ON t.owner=a.id"));
    }
    static void reject(Connection c, String sql, String state) throws Exception {
        var point=c.setSavepoint();
        var error=assertThrows(SQLException.class,()->{try(var statement=c.createStatement()){statement.execute(sql);}});
        assertEquals(state,error.getSQLState());c.rollback(point);
    }
    @Test @Order(2) void enforcesOwnerRoleUniquenessAndDailyCap() throws Exception {
        assertEquals("1",scalar("SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_name='attempt'"),"Durable attempt constraints require V2");
        try(var c=db();var s=c.createStatement()){
            c.setAutoCommit(false);
            s.execute("INSERT INTO account VALUES ('10000000-0000-4000-8000-000000000002','second-fixture','Second fixture','fixture-hash','ACTIVE')");
            s.execute("INSERT INTO timeline VALUES ('20000000-0000-4000-8000-000000000002','10000000-0000-4000-8000-000000000002',1)");
            s.execute("INSERT INTO turn(id,owner,timeline,client_id) VALUES ('30000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000001','20000000-0000-4000-8000-000000000001','40000000-0000-4000-8000-000000000001')");
            s.execute("INSERT INTO turn(id,owner,timeline,client_id) VALUES ('30000000-0000-4000-8000-000000000002','10000000-0000-4000-8000-000000000002','20000000-0000-4000-8000-000000000002','40000000-0000-4000-8000-000000000002')");
            s.execute("INSERT INTO attempt(id,owner,timeline,turn_id,ordinal,status,epoch,identity_version,identity_hash,created_at,deadline_at) VALUES ('50000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000001','20000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001',1,'QUEUED',1,'jelly-canon-v1','fixture-hash',now(),now()+interval '120 seconds')");
            s.execute("INSERT INTO message(id,owner,timeline,turn_id,seq,role,content) VALUES ('60000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000001','20000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001',1,'USER','synthetic')");
            s.execute("INSERT INTO message(id,owner,timeline,turn_id,attempt_id,seq,role,content) VALUES ('60000000-0000-4000-8000-000000000002','10000000-0000-4000-8000-000000000001','20000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001','50000000-0000-4000-8000-000000000001',2,'ASSISTANT','synthetic')");
            s.execute("INSERT INTO evidence(id,owner,source_seq,message_id) VALUES ('70000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000001',1,'60000000-0000-4000-8000-000000000001')");
            reject(c,"INSERT INTO turn(id,owner,timeline,client_id) SELECT '30000000-0000-4000-8000-000000000003',owner,timeline,client_id FROM turn WHERE owner='10000000-0000-4000-8000-000000000001'","23505");
            reject(c,"INSERT INTO attempt(id,owner,timeline,turn_id,ordinal,retry_id,status,epoch,identity_version,identity_hash,created_at,deadline_at) SELECT '50000000-0000-4000-8000-000000000002',owner,timeline,turn_id,2,'80000000-0000-4000-8000-000000000001','QUEUED',epoch,identity_version,identity_hash,created_at,deadline_at FROM attempt","23505");
            reject(c,"INSERT INTO evidence(id,owner,source_seq,message_id) SELECT '70000000-0000-4000-8000-000000000002',owner,2,message_id FROM evidence","23505");
            reject(c,"INSERT INTO evidence(id,owner,source_seq,message_id) VALUES ('70000000-0000-4000-8000-000000000003','10000000-0000-4000-8000-000000000001',3,'60000000-0000-4000-8000-000000000002')","23503");
            reject(c,"INSERT INTO evidence(id,owner,source_seq,message_id) VALUES ('70000000-0000-4000-8000-000000000004','10000000-0000-4000-8000-000000000002',1,'60000000-0000-4000-8000-000000000001')","23503");
            reject(c,"INSERT INTO message(id,owner,timeline,turn_id,attempt_id,seq,role,content) VALUES ('60000000-0000-4000-8000-000000000003','10000000-0000-4000-8000-000000000002','20000000-0000-4000-8000-000000000002','30000000-0000-4000-8000-000000000002','50000000-0000-4000-8000-000000000001',1,'ASSISTANT','synthetic')","23503");
            reject(c,"INSERT INTO usage_day(owner,day_utc,used_units,reserved_units) VALUES ('10000000-0000-4000-8000-000000000001',current_date,140000,1)","23514");
            reject(c,"UPDATE settings SET next_source_seq=0","23514");
            c.rollback();
        }
    }

    @Test @Order(3) void appendAndSequenceRollbackWithoutDuplicateTextOrRetroactiveEligibility() throws Exception {
        var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);
        var jdbc=org.springframework.jdbc.core.simple.JdbcClient.create(ds);
        var tx=new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds));
        var sources=new com.jellyai.evidence.UserEvidence(jdbc,new com.jellyai.account.OwnerPolicies(jdbc));
        var owner=java.util.UUID.fromString("10000000-0000-4000-8000-000000000001");
        var message=java.util.UUID.fromString("60000000-0000-4000-8000-000000000001");
        var observed=java.time.Instant.parse("2026-12-16T12:00:00Z");
        assertThrows(IllegalArgumentException.class,()->sources.scanCommitted(owner,-1,20));
        assertThrows(IllegalArgumentException.class,()->sources.scanCommitted(owner,0,51));
        assertThrows(IllegalStateException.class,()->sources.appendChat(new com.jellyai.evidence.UserEvidence.Append(owner,message,observed,1,false)),"Append requires caller transaction");
        tx.executeWithoutResult(status->{
            jdbc.sql("INSERT INTO turn(id,owner,timeline,client_id) VALUES ('30000000-0000-4000-8000-000000000001',?,'20000000-0000-4000-8000-000000000001','40000000-0000-4000-8000-000000000001')").param(owner).update();
            jdbc.sql("INSERT INTO message(id,owner,timeline,turn_id,seq,role,content,created_at) VALUES (?,?,'20000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001',1,'USER','synthetic',?)").params(message,owner,java.sql.Timestamp.from(observed)).update();
            assertThrows(IllegalStateException.class,()->sources.scanCommitted(owner,0,20));
            var first=sources.appendChat(new com.jellyai.evidence.UserEvidence.Append(owner,message,observed,1,false));
            assertNotNull(first);assertEquals(1,first.sourceSeq());assertFalse(first.autoAllowedAtIngest());
            jdbc.sql("UPDATE settings SET auto_enabled=true WHERE owner=?").param(owner).update();
            var repeated=sources.appendChat(new com.jellyai.evidence.UserEvidence.Append(owner,message,observed,1,true));
            assertEquals(first.id(),repeated.id());assertEquals(1,repeated.sourceSeq());assertFalse(repeated.autoAllowedAtIngest());
            assertThrows(IllegalArgumentException.class,()->sources.appendChat(new com.jellyai.evidence.UserEvidence.Append(owner,message,observed,2,true)));
            var other=java.util.concurrent.CompletableFuture.supplyAsync(()->sources.scanCommitted(owner,0,50));
            assertTrue(other.join().isEmpty(),"Other committed-reader connection must not see in-flight source");
            // V12 adds a body only for explicit/edit evidence. Exercise the database invariant on a real chat row.
            assertTrue(jdbc.sql("SELECT kind='CHAT_USER_MESSAGE' AND message_id=? AND text IS NULL FROM evidence WHERE id=?")
                .params(message,first.id()).query(Boolean.class).single());
            var rejected=assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->
                jdbc.sql("UPDATE evidence SET text='synthetic duplicate' WHERE id=?").param(first.id()).update());
            assertEquals("23514",((java.sql.SQLException)rejected.getMostSpecificCause()).getSQLState());
            assertTrue(rejected.getMostSpecificCause().getMessage().contains("evidence_variant"));
            status.setRollbackOnly();
        });
        assertEquals("0",scalar("SELECT count(*) FROM evidence"));
        assertEquals("1|false",scalar("SELECT next_source_seq||'|'||auto_enabled FROM settings"));
        assertEquals("0",scalar("SELECT count(*) FROM message"));
        assertEquals("0",scalar("SELECT count(*) FROM information_schema.columns WHERE table_name='evidence' AND column_name='content'"));
    }


    @Test @Order(4) void committedEvidenceIsOwnerScopedAndConcurrentAppendIsIdempotent() throws Exception {
        var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);
        var jdbc=org.springframework.jdbc.core.simple.JdbcClient.create(ds);
        var tx=new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds));
        var sources=new com.jellyai.evidence.UserEvidence(jdbc,new com.jellyai.account.OwnerPolicies(jdbc));
        var owner=java.util.UUID.fromString("10000000-0000-4000-8000-000000000001");
        var message=java.util.UUID.fromString("60000000-0000-4000-8000-000000000003");
        var observed=java.time.Instant.parse("2026-12-16T12:00:00Z");
        tx.executeWithoutResult(status->{
            jdbc.sql("INSERT INTO turn(id,owner,timeline,client_id) VALUES ('30000000-0000-4000-8000-000000000003',?,'20000000-0000-4000-8000-000000000001','40000000-0000-4000-8000-000000000003')").param(owner).update();
            jdbc.sql("INSERT INTO message(id,owner,timeline,turn_id,seq,role,content,created_at) VALUES (?,?,'20000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000003',1,'USER','synthetic committed source',?)").params(message,owner,java.sql.Timestamp.from(observed)).update();
        });
        try {
            var barrier=new java.util.concurrent.CyclicBarrier(2);
            try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
                java.util.concurrent.Callable<com.jellyai.evidence.UserEvidence.Source> append=()->{
                    barrier.await(5,java.util.concurrent.TimeUnit.SECONDS);
                    return tx.execute(status->sources.appendChat(new com.jellyai.evidence.UserEvidence.Append(owner,message,observed,1,false)));
                };
                var one=pool.submit(append);var two=pool.submit(append);
                var a=one.get(10,java.util.concurrent.TimeUnit.SECONDS);var b=two.get(10,java.util.concurrent.TimeUnit.SECONDS);
                assertEquals(a.id(),b.id());assertEquals(1,a.sourceSeq());assertFalse(a.autoAllowedAtIngest());
                var page=sources.scanCommitted(owner,0,1);assertEquals(1,page.size());assertEquals(a.id(),page.getFirst().id());assertEquals(message,page.getFirst().userMessageId());assertEquals(observed,page.getFirst().observedAt());
                assertTrue(sources.scanCommitted(owner,1,50).isEmpty());
                assertTrue(sources.scanCommitted(java.util.UUID.fromString("10000000-0000-4000-8000-000000000002"),0,50).isEmpty());
                assertEquals("1",scalar("SELECT count(*) FROM evidence"));assertEquals("2",scalar("SELECT next_source_seq FROM settings"));
            }
        } finally {
            tx.executeWithoutResult(status->{
                jdbc.sql("DELETE FROM evidence WHERE owner=? AND message_id=?").params(owner,message).update();
                jdbc.sql("DELETE FROM message WHERE owner=? AND id=?").params(owner,message).update();
                jdbc.sql("DELETE FROM turn WHERE owner=? AND id='30000000-0000-4000-8000-000000000003'").param(owner).update();
                jdbc.sql("UPDATE settings SET next_source_seq=1 WHERE owner=?").param(owner).update();
            });
        }
    }

    static com.jellyai.conversation.ConversationStore store() {return store(java.time.Clock.fixed(java.time.Instant.parse("2026-12-16T12:00:00Z"),java.time.ZoneOffset.UTC));}
    static com.jellyai.conversation.ConversationStore store(java.time.Clock clock) {
        var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);
        var jdbc=org.springframework.jdbc.core.simple.JdbcClient.create(ds);
        return new com.jellyai.conversation.ConversationStore(jdbc,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),new com.jellyai.account.OwnerPolicies(jdbc),new com.jellyai.evidence.UserEvidence(jdbc,new com.jellyai.account.OwnerPolicies(jdbc)),new com.jellyai.context.SyntheticContext(clock),clock);
    }
    static java.util.UUID owner() {return java.util.UUID.fromString("10000000-0000-4000-8000-000000000001");}
    static void clearConversationFixture() throws Exception {
        try(var c=db();var s=c.createStatement()) {
            c.setAutoCommit(false);
            s.execute("DELETE FROM attempt_memory_root");s.execute("DELETE FROM attempt_context_binding");s.execute("DELETE FROM attempt_evidence");s.execute("UPDATE turn SET selected_attempt=NULL");s.execute("DELETE FROM evidence");s.execute("DELETE FROM message");s.execute("DELETE FROM attempt");s.execute("DELETE FROM turn");s.execute("DELETE FROM usage_day");s.execute("UPDATE timeline SET next_seq=1");s.execute("UPDATE settings SET next_source_seq=1,auto_enabled=false,epoch=1");c.commit();
        }
    }
    @Test @Order(5) void entireAcceptRollsBackWhenEvidenceWriteFails() throws Exception {
        try(var c=db();var sql=c.createStatement()) {
            sql.execute("CREATE FUNCTION fixture_reject_evidence() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'synthetic evidence rejection'; END $$");
            sql.execute("CREATE TRIGGER fixture_reject_evidence BEFORE INSERT ON evidence FOR EACH ROW EXECUTE FUNCTION fixture_reject_evidence()");
        }
        try {
            assertThrows(org.springframework.dao.DataAccessException.class,()->store().accept(owner(),java.util.UUID.randomUUID(),"synthetic rollback"),"Evidence failure must abort application transaction");
            for(String table:java.util.List.of("turn","message","attempt","evidence"))assertEquals("0",scalar("SELECT count(*) FROM "+table));
            assertEquals("1|1",scalar("SELECT t.next_seq||'|'||s.next_source_seq FROM timeline t JOIN settings s ON s.owner=t.owner"));
        } finally {
            try(var c=db();var sql=c.createStatement()){sql.execute("DROP TRIGGER fixture_reject_evidence ON evidence");sql.execute("DROP FUNCTION fixture_reject_evidence()");}
            clearConversationFixture();
        }
    }
    @Test @Order(6) void acceptCommitsCompleteGraphAndReplayPrecedesInputAndBusy() throws Exception {
        var service=store();var operation=java.util.UUID.randomUUID();String text="  synthetic exact\n";
        try {
            var accepted=service.accept(owner(),operation,text);assertNotNull(accepted,"Accepted turn/message/Evidence/attempt must be persisted atomically");assertTrue(accepted.created());var receipt=accepted.receipt();assertEquals("QUEUED",receipt.status());assertEquals("/api/v1/chat/attempts/"+receipt.attemptId(),receipt.statusUrl());
            for(String table:java.util.List.of("turn","message","attempt","evidence"))assertEquals("1",scalar("SELECT count(*) FROM "+table));
            assertEquals(text,scalar("SELECT content FROM message"));assertEquals("USER|1",scalar("SELECT role||'|'||seq FROM message"));
            assertEquals("false|1",scalar("SELECT auto_allowed_at_ingest||'|'||source_seq FROM evidence"));
            assertEquals("1|jelly-canon-v1|a1cbcbfe9d321bf892925e34d0b6d4c86c209b415315fcde3772eca4cd80f5f7|120",scalar("SELECT epoch||'|'||identity_version||'|'||identity_hash||'|'||extract(epoch from (deadline_at-created_at))::int FROM attempt"));
            var replay=service.accept(owner(),operation,text);assertFalse(replay.created());assertEquals(receipt,replay.receipt());
            var conflict=assertThrows(com.jellyai.conversation.ConversationFault.class,()->service.accept(owner(),operation,""));assertEquals(409,conflict.status());assertEquals("IDEMPOTENCY_CONFLICT",conflict.code());
            var invalid=assertThrows(com.jellyai.conversation.ConversationFault.class,()->service.accept(owner(),java.util.UUID.randomUUID()," "));assertEquals(422,invalid.status());
            var busy=assertThrows(com.jellyai.conversation.ConversationFault.class,()->service.accept(owner(),java.util.UUID.randomUUID(),"valid new input"));assertEquals("GENERATION_BUSY",busy.code());
            assertEquals("2|2",scalar("SELECT t.next_seq||'|'||s.next_source_seq FROM timeline t JOIN settings s ON s.owner=t.owner"));
            try(var c=db();var sql=c.createStatement()){sql.execute("UPDATE evidence SET state='SUPPRESSED'");}
            assertEquals(receipt,service.accept(owner(),operation,text).receipt(),"History-view replay does not grant CURRENT_INPUT dispatch rights");
            try(var c=db();var sql=c.createStatement()){sql.execute("UPDATE evidence SET state='PURGED'");}
            var hidden=assertThrows(com.jellyai.conversation.ConversationFault.class,()->service.accept(owner(),operation,""));assertEquals(404,hidden.status());
        } finally {clearConversationFixture();}
    }

    @Test @Order(7) void simultaneousSameOperationCreatesOneGraphAndReturnsOneReplay() throws Exception {
        var service=store();var operation=java.util.UUID.randomUUID();var barrier=new java.util.concurrent.CyclicBarrier(2);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<com.jellyai.conversation.ConversationStore.Accepted> send=()->{barrier.await(5,java.util.concurrent.TimeUnit.SECONDS);return service.accept(owner(),operation,"synthetic concurrent same ID");};
            var a=pool.submit(send);var b=pool.submit(send);var first=a.get(10,java.util.concurrent.TimeUnit.SECONDS);var second=b.get(10,java.util.concurrent.TimeUnit.SECONDS);
            assertEquals(first.receipt(),second.receipt());assertNotEquals(first.created(),second.created());
            for(String table:java.util.List.of("turn","message","attempt","evidence"))assertEquals("1",scalar("SELECT count(*) FROM "+table));
            assertEquals("2|2",scalar("SELECT t.next_seq||'|'||s.next_source_seq FROM timeline t JOIN settings s ON s.owner=t.owner"));
        } finally {clearConversationFixture();}
    }
    @Test @Order(8) void simultaneousDifferentOperationsRejectLoserAsBusinessBusy() throws Exception {
        var service=store();var barrier=new java.util.concurrent.CyclicBarrier(2);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Object> send=()->{
                var operation=java.util.UUID.randomUUID();barrier.await(5,java.util.concurrent.TimeUnit.SECONDS);
                try{return service.accept(owner(),operation,"synthetic concurrent "+operation);}catch(com.jellyai.conversation.ConversationFault rejected){return rejected;}
            };
            var a=pool.submit(send);var b=pool.submit(send);var results=java.util.List.of(a.get(10,java.util.concurrent.TimeUnit.SECONDS),b.get(10,java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(1,results.stream().filter(com.jellyai.conversation.ConversationStore.Accepted.class::isInstance).count());
            var rejected=(com.jellyai.conversation.ConversationFault)results.stream().filter(com.jellyai.conversation.ConversationFault.class::isInstance).findFirst().orElseThrow();
            assertEquals(409,rejected.status());assertEquals("GENERATION_BUSY",rejected.code());
            for(String table:java.util.List.of("turn","message","attempt","evidence"))assertEquals("1",scalar("SELECT count(*) FROM "+table));
            assertEquals("2|2",scalar("SELECT t.next_seq||'|'||s.next_source_seq FROM timeline t JOIN settings s ON s.owner=t.owner"));
        } finally {clearConversationFixture();}
    }
    @Test @Order(9) void lateAttemptFailureRollsBackPreviouslyAppendedEvidenceAndSequences() throws Exception {
        try(var c=db();var sql=c.createStatement()){
            sql.execute("CREATE FUNCTION fixture_reject_attempt() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'synthetic attempt rejection'; END $$");
            sql.execute("CREATE TRIGGER fixture_reject_attempt BEFORE INSERT ON attempt FOR EACH ROW EXECUTE FUNCTION fixture_reject_attempt()");
        }
        try {
            assertThrows(org.springframework.dao.DataAccessException.class,()->store().accept(owner(),java.util.UUID.randomUUID(),"synthetic late failure"));
            for(String table:java.util.List.of("turn","message","attempt","evidence"))assertEquals("0",scalar("SELECT count(*) FROM "+table));
            assertEquals("1|1",scalar("SELECT t.next_seq||'|'||s.next_source_seq FROM timeline t JOIN settings s ON s.owner=t.owner"));
        } finally {
            try(var c=db();var sql=c.createStatement()){sql.execute("DROP TRIGGER fixture_reject_attempt ON attempt");sql.execute("DROP FUNCTION fixture_reject_attempt()");}
            clearConversationFixture();
        }
    }

    @Test @Order(10) void snapshotIsOwnerScopedReadOnlyAndNeverExposesPartialMessage() throws Exception {
        var service=store();
        try {
            var accepted=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic snapshot");var receipt=accepted.receipt();
            var queued=service.snapshot(owner(),receipt.attemptId());assertNotNull(queued,"GET projection must observe a persisted attempt");assertEquals("QUEUED",queued.status());assertNull(queued.message());assertNull(queued.error());assertTrue(queued.sources().isEmpty());
            try(var c=db();var sql=c.createStatement()) {
                sql.execute("INSERT INTO account VALUES ('10000000-0000-4000-8000-000000000002','foreign-fixture','Foreign fixture','fixture-hash','ACTIVE')");
                sql.execute("INSERT INTO settings(owner) VALUES ('10000000-0000-4000-8000-000000000002')");
                sql.execute("INSERT INTO timeline(id,owner) VALUES ('20000000-0000-4000-8000-000000000002','10000000-0000-4000-8000-000000000002')");
            }
            var foreign=assertThrows(com.jellyai.conversation.ConversationFault.class,()->service.snapshot(java.util.UUID.fromString("10000000-0000-4000-8000-000000000002"),receipt.attemptId()));assertEquals(404,foreign.status());
            var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);var jdbc=org.springframework.jdbc.core.simple.JdbcClient.create(ds);
            jdbc.sql("INSERT INTO message(id,owner,timeline,turn_id,attempt_id,seq,role,content,created_at) VALUES (?,?,'20000000-0000-4000-8000-000000000001',?,?,2,'ASSISTANT','synthetic partial never visible','2026-12-16T12:00:01Z')").params(java.util.UUID.randomUUID(),owner(),receipt.turnId(),receipt.attemptId()).update();
            jdbc.sql("UPDATE timeline SET next_seq=3 WHERE owner=?").param(owner()).update();
            jdbc.sql("UPDATE attempt SET status='RUNNING',lease_token=?,lease_until='2026-12-16T12:00:30Z' WHERE id=?").params(java.util.UUID.randomUUID(),receipt.attemptId()).update();
            assertNull(service.snapshot(owner(),receipt.attemptId()).message());
            jdbc.sql("UPDATE attempt SET status='FAILED',error_code='BUDGET_EXCEEDED' WHERE id=?").param(receipt.attemptId()).update();
            var failed=service.snapshot(owner(),receipt.attemptId());assertNull(failed.message());assertEquals("BUDGET_EXCEEDED",failed.error().code());assertFalse(failed.error().retryable());
            jdbc.sql("UPDATE attempt SET status='CANCELLED' WHERE id=?").param(receipt.attemptId()).update();
            assertNull(service.snapshot(owner(),receipt.attemptId()).error());
            jdbc.sql("UPDATE message SET content='synthetic committed answer' WHERE role='ASSISTANT'").update();
            jdbc.sql("UPDATE attempt SET status='COMPLETED' WHERE id=?").param(receipt.attemptId()).update();
            var completed=service.snapshot(owner(),receipt.attemptId());assertEquals("synthetic committed answer",completed.message().text());assertNull(completed.error());assertEquals(java.time.Instant.parse("2026-12-16T12:00:01Z"),completed.message().createdAt());
            assertEquals("3",scalar("SELECT next_seq FROM timeline WHERE owner='10000000-0000-4000-8000-000000000001'"));assertEquals("COMPLETED",scalar("SELECT status FROM attempt"));assertEquals("2",scalar("SELECT count(*) FROM message"));
            jdbc.sql("UPDATE evidence SET state='PURGED' WHERE owner=?").param(owner()).update();
            assertEquals(404,assertThrows(com.jellyai.conversation.ConversationFault.class,()->service.snapshot(owner(),receipt.attemptId())).status());
        } finally {
            clearConversationFixture();
            try(var c=db();var sql=c.createStatement()){sql.execute("DELETE FROM timeline WHERE owner='10000000-0000-4000-8000-000000000002'");sql.execute("DELETE FROM settings WHERE owner='10000000-0000-4000-8000-000000000002'");sql.execute("DELETE FROM account WHERE id='10000000-0000-4000-8000-000000000002'");}
        }
    }

    static final class MutableClock extends java.time.Clock {
        private final java.util.concurrent.atomic.AtomicReference<java.time.Instant> now;
        private final java.time.ZoneId zone;
        MutableClock(String instant){this(new java.util.concurrent.atomic.AtomicReference<>(java.time.Instant.parse(instant)),java.time.ZoneOffset.UTC);}
        private MutableClock(java.util.concurrent.atomic.AtomicReference<java.time.Instant> now,java.time.ZoneId zone){this.now=now;this.zone=zone;}
        void advance(long seconds){now.updateAndGet(v->v.plusSeconds(seconds));}
        public java.time.Instant instant(){return now.get();}
        public java.time.ZoneId getZone(){return zone;}
        public java.time.Clock withZone(java.time.ZoneId zone){return new MutableClock(now,zone);}
    }
    static com.jellyai.conversation.AttemptLifecycle lifecycle(java.time.Clock clock){
        var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);var jdbc=org.springframework.jdbc.core.simple.JdbcClient.create(ds);var policies=new com.jellyai.account.OwnerPolicies(jdbc);
        return new com.jellyai.conversation.AttemptLifecycle(jdbc,new org.springframework.jdbc.datasource.DataSourceTransactionManager(ds),policies,new com.jellyai.evidence.UserEvidence(jdbc,policies),new com.jellyai.context.SyntheticContext(clock),clock);
    }
    @Test @Order(11) void claimHasFencedLeaseAndRenewalCannotResurrectExpiredWork() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var worker=lifecycle(clock);
        try {
            var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic lease").receipt();
            var claimed=worker.claim(receipt.attemptId());assertTrue(claimed.isPresent(),"Eligible QUEUED attempt must be claimed once");var claim=claimed.orElseThrow();
            assertEquals("RUNNING",service.snapshot(owner(),receipt.attemptId()).status());assertEquals("30",scalar("SELECT extract(epoch from (lease_until-created_at))::int FROM attempt"));
            assertTrue(worker.claim(receipt.attemptId()).isEmpty(),"RUNNING is never silently claimed again");
            assertFalse(worker.renew(new com.jellyai.conversation.AttemptLifecycle.Claim(owner(),receipt.attemptId(),java.util.UUID.randomUUID())));assertEquals("30",scalar("SELECT extract(epoch from (lease_until-created_at))::int FROM attempt"));
            clock.advance(10);assertTrue(worker.renew(claim));assertEquals("40",scalar("SELECT extract(epoch from (lease_until-created_at))::int FROM attempt"));
            clock.advance(30);assertFalse(worker.renew(claim),"Exact lease expiry fences renewal");
            assertEquals("FAILED",service.snapshot(owner(),receipt.attemptId()).status());assertEquals("LEASE_EXPIRED",service.snapshot(owner(),receipt.attemptId()).error().code());assertTrue(worker.claim(receipt.attemptId()).isEmpty());assertEquals("1",scalar("SELECT count(*) FROM evidence"));
        } finally {clearConversationFixture();}
    }
    @Test @Order(12) void absoluteDeadlineIncludesQueueAndRejectsClaimAtExactBoundary() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var worker=lifecycle(clock);
        try {
            var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic expired queue").receipt();clock.advance(120);
            assertTrue(worker.claim(receipt.attemptId()).isEmpty());assertEquals("FAILED",service.snapshot(owner(),receipt.attemptId()).status(),"Queued deadline failure must be persisted without dispatch");assertEquals("DEADLINE_EXCEEDED",service.snapshot(owner(),receipt.attemptId()).error().code());assertEquals("0",scalar("SELECT count(*) FROM usage_day"));
        } finally {clearConversationFixture();}
    }

    @Test @Order(13) void admissionPinsCurrentInputLineageAndReservesOnceWithMemoryFlagsOff() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var worker=lifecycle(clock);
        try {
            var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic admitted").receipt();var claim=worker.claim(receipt.attemptId()).orElseThrow();clock.advance(1);
            var admitted=worker.admit(claim);assertTrue(admitted.isPresent(),"Authorized current input must be admitted with durable quota before dispatch");var dispatch=admitted.orElseThrow();
            assertTrue(dispatch.envelope().serialized().contains("2026-12-16T12:00:01.000Z"));assertTrue(dispatch.envelope().serialized().contains("synthetic admitted"));assertTrue(dispatch.remainingNanos()<=119_000_000_000L);assertNotNull(dispatch.reservationId());
            assertEquals("14000|0|2026-12-16",scalar("SELECT reserved_units||'|'||used_units||'|'||day_utc FROM usage_day"));
            assertEquals("RESERVED|14000|true|2026-12-16",scalar("SELECT reservation_state||'|'||reserved_units||'|'||dispatch_permitted||'|'||reservation_day FROM attempt"));
            assertEquals("CURRENT_INPUT",scalar("SELECT use_purpose FROM attempt_evidence"));assertEquals("1",scalar("SELECT count(*) FROM attempt_evidence"));assertEquals("false|false|false",scalar("SELECT s.auto_enabled||'|'||s.recall_enabled||'|'||e.auto_allowed_at_ingest FROM settings s JOIN evidence e ON e.owner=s.owner"));
            assertTrue(worker.admit(claim).isEmpty(),"A duplicate admission never grants another dispatch");assertEquals("14000|0",scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));
            clock.advance(29);assertFalse(worker.renew(claim));assertEquals("0|14000",scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));assertEquals("SETTLED_CONSERVATIVE|14000",scalar("SELECT reservation_state||'|'||charged_units FROM attempt"));
        } finally {clearConversationFixture();}
    }
    @Test @Order(14) void admissionHonorsExactDurableDailyCapAndRetainsAcceptedEvidence() throws Exception {
        for(int used:java.util.List.of(126000,126001,140000)){
            var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var worker=lifecycle(clock);
            try {
                try(var c=db();var sql=c.createStatement()){sql.execute("INSERT INTO usage_day(owner,day_utc,used_units) VALUES ('10000000-0000-4000-8000-000000000001','2026-12-16',"+used+")");}
                var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic quota cap").receipt();var claim=worker.claim(receipt.attemptId()).orElseThrow();var admitted=worker.admit(claim);
                if(used==126000){assertTrue(admitted.isPresent(),"Exact140000 aggregate is allowed");assertEquals("14000|126000",scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));}
                else{assertTrue(admitted.isEmpty());var failed=service.snapshot(owner(),receipt.attemptId());assertEquals("FAILED",failed.status());assertEquals("BUDGET_EXCEEDED",failed.error().code());assertEquals("0|"+used,scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));assertEquals("NONE|0|false",scalar("SELECT reservation_state||'|'||reserved_units||'|'||dispatch_permitted FROM attempt"));}
                assertEquals("1",scalar("SELECT count(*) FROM evidence"));assertEquals("1",scalar("SELECT count(*) FROM message"));
            } finally {clearConversationFixture();}
        }
    }
    @Test @Order(15) void concurrentAdmissionGrantsOnePermitAndOneReservation() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var first=lifecycle(clock);var second=lifecycle(clock);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic same-attempt admission").receipt();var claim=first.claim(receipt.attemptId()).orElseThrow();var gate=new java.util.concurrent.CyclicBarrier(2);
            var a=pool.submit(()->{gate.await(5,java.util.concurrent.TimeUnit.SECONDS);return first.admit(claim);});var b=pool.submit(()->{gate.await(5,java.util.concurrent.TimeUnit.SECONDS);return second.admit(claim);});
            assertEquals(1,java.util.List.of(a.get(10,java.util.concurrent.TimeUnit.SECONDS),b.get(10,java.util.concurrent.TimeUnit.SECONDS)).stream().filter(java.util.Optional::isPresent).count(),"Two consumers cannot both hand off one attempt");assertEquals("14000|0",scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));assertEquals("1",scalar("SELECT count(*) FROM attempt_evidence"));
        } finally {clearConversationFixture();}
    }
    @Test @Order(16) void admissionRechecksDeadlineLeaseEpochAndActiveSourceBeforePermit() throws Exception {
        for(String invalid:java.util.List.of("deadline","lease","epoch","source")){
            var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var worker=lifecycle(clock);
            try {
                var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic invalidated "+invalid).receipt();var claim=worker.claim(receipt.attemptId()).orElseThrow();
                if(invalid.equals("deadline"))clock.advance(120);else if(invalid.equals("lease"))clock.advance(30);else try(var c=db();var sql=c.createStatement()){sql.execute(invalid.equals("epoch")?"UPDATE settings SET epoch=2":"UPDATE evidence SET state='SUPPRESSED'");}
                assertTrue(worker.admit(claim).isEmpty());assertEquals(invalid.equals("deadline")||invalid.equals("lease")?"FAILED":"CANCELLED",service.snapshot(owner(),receipt.attemptId()).status());assertEquals("0",scalar("SELECT count(*) FROM usage_day"));assertEquals("0",scalar("SELECT count(*) FROM attempt_evidence"));assertEquals("false",scalar("SELECT dispatch_permitted::text FROM attempt"));
            } finally {clearConversationFixture();}
        }
    }

    static com.jellyai.gateway.ModelGateway.Result completed(com.jellyai.conversation.AttemptLifecycle.Dispatch dispatch,String text){
        return new com.jellyai.gateway.ModelGateway.Result(com.jellyai.gateway.ModelGateway.Kind.COMPLETE,text,null,new com.jellyai.gateway.ModelGateway.Usage(com.jellyai.gateway.ModelGateway.UsageKind.KNOWN,dispatch.envelope().units(),text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length));
    }
    @Test @Order(17) void finishAtomicallyPublishesAssistantSelectedAttemptAndKnownUsageOnce() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var worker=lifecycle(clock);
        try {
            var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic finished").receipt();var dispatch=worker.admit(worker.claim(receipt.attemptId()).orElseThrow()).orElseThrow();var result=completed(dispatch,"synthetic committed answer");
            assertTrue(worker.finish(dispatch,result,1_000_000),"Valid final result must commit assistant and terminal together");var snapshot=service.snapshot(owner(),receipt.attemptId());assertEquals("COMPLETED",snapshot.status());assertEquals(result.text(),snapshot.message().text());assertNull(snapshot.error());
            assertEquals("USER,ASSISTANT",scalar("SELECT string_agg(role,',' ORDER BY seq) FROM message"));assertEquals("1,2",scalar("SELECT string_agg(seq::text,',' ORDER BY seq) FROM message"));assertEquals(receipt.attemptId().toString(),scalar("SELECT selected_attempt FROM turn"));assertEquals("1",scalar("SELECT count(*) FROM evidence"));assertEquals("1",scalar("SELECT count(*) FROM attempt_evidence"));
            long charge=dispatch.envelope().units()+result.usage().outputUnits();assertEquals("0|"+charge,scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));assertEquals("SETTLED_KNOWN|"+charge+"|1",scalar("SELECT reservation_state||'|'||charged_units||'|'||reconciliation_version FROM attempt"));
            assertFalse(worker.finish(dispatch,result,1_000_000));worker.cancel(owner(),receipt.attemptId());assertEquals(snapshot,service.snapshot(owner(),receipt.attemptId()));assertEquals("2",scalar("SELECT count(*) FROM message"));assertEquals("0|"+charge,scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));
        } finally {clearConversationFixture();}
    }
    @Test @Order(18) void failedAssistantInsertRollsBackFinishAndReservationSettlement() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var worker=lifecycle(clock);
        try {
            var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic finish rollback").receipt();var dispatch=worker.admit(worker.claim(receipt.attemptId()).orElseThrow()).orElseThrow();var result=completed(dispatch,"synthetic same cached result");
            try(var c=db();var sql=c.createStatement()){
                sql.execute("CREATE FUNCTION fixture_reject_assistant() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'synthetic assistant rejection'; END $$");
                sql.execute("CREATE TRIGGER fixture_reject_assistant BEFORE INSERT ON message FOR EACH ROW WHEN (NEW.role='ASSISTANT') EXECUTE FUNCTION fixture_reject_assistant()");
            }
            try {assertThrows(org.springframework.dao.DataAccessException.class,()->worker.finish(dispatch,result,1_000_000));assertEquals("RUNNING",service.snapshot(owner(),receipt.attemptId()).status());assertEquals("1",scalar("SELECT count(*) FROM message"));assertEquals("0",scalar("SELECT count(*) FROM turn WHERE selected_attempt IS NOT NULL"));assertEquals("14000|0",scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));assertEquals("2",scalar("SELECT next_seq FROM timeline"));}
            finally {try(var c=db();var sql=c.createStatement()){sql.execute("DROP TRIGGER fixture_reject_assistant ON message");sql.execute("DROP FUNCTION fixture_reject_assistant()");}}
            assertTrue(worker.finish(dispatch,result,1_000_000),"Retrying the same cached result commit is not another model invocation");assertEquals("2",scalar("SELECT count(*) FROM message"));
        } finally {clearConversationFixture();}
    }
    @Test @Order(19) void queuedCancelIsIdempotentAndLateKnownOutcomeOnlyReconcilesStoredUtcDay() throws Exception {
        var clock=new MutableClock("2026-12-16T23:59:50Z");var service=store(clock);var worker=lifecycle(clock);
        try {
            var queued=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic queued cancel").receipt();worker.cancel(owner(),queued.attemptId());assertEquals("CANCELLED",service.snapshot(owner(),queued.attemptId()).status(),"Explicit queued cancel must be persisted");worker.cancel(owner(),queued.attemptId());assertEquals("0",scalar("SELECT count(*) FROM usage_day"));assertTrue(worker.claim(queued.attemptId()).isEmpty());
            clearConversationFixture();
            var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic cancelled dispatch").receipt();var dispatch=worker.admit(worker.claim(receipt.attemptId()).orElseThrow()).orElseThrow();worker.cancel(owner(),receipt.attemptId());var cancelled=service.snapshot(owner(),receipt.attemptId());assertEquals("CANCELLED",cancelled.status());assertEquals("0|14000",scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));
            clock.advance(20);try(var c=db();var sql=c.createStatement()){sql.execute("INSERT INTO usage_day(owner,day_utc,used_units) VALUES ('10000000-0000-4000-8000-000000000001','2026-12-17',7)");}
            var known=completed(dispatch,"late");assertFalse(worker.finish(dispatch,known,1_000_000));long charge=dispatch.envelope().units()+4;
            assertEquals(Long.toString(charge),scalar("SELECT used_units FROM usage_day WHERE day_utc='2026-12-16'"));assertEquals("7",scalar("SELECT used_units FROM usage_day WHERE day_utc='2026-12-17'"));assertEquals("SETTLED_KNOWN|2",scalar("SELECT reservation_state||'|'||reconciliation_version FROM attempt"));assertEquals(cancelled,service.snapshot(owner(),receipt.attemptId()));assertEquals("1",scalar("SELECT count(*) FROM message"));assertEquals("2",scalar("SELECT next_seq FROM timeline"));assertEquals("0",scalar("SELECT count(*) FROM turn WHERE selected_attempt IS NOT NULL"));
            assertFalse(worker.finish(dispatch,known,1_000_000));worker.cancel(owner(),receipt.attemptId());assertEquals("SETTLED_KNOWN|2",scalar("SELECT reservation_state||'|'||reconciliation_version FROM attempt"));
        } finally {clearConversationFixture();}
    }
    @Test @Order(20) void finishGuardsDeadlineLeaseEpochSourceMonotonicAndOutputCap() throws Exception {
        for(String invalid:java.util.List.of("deadline","lease","epoch","source","monotonic","output","unknownUsage")){
            var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var worker=lifecycle(clock);
            try {
                var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic guarded finish "+invalid).receipt();var dispatch=worker.admit(worker.claim(receipt.attemptId()).orElseThrow()).orElseThrow();var result=completed(dispatch,invalid.equals("output")?"a".repeat(2001):"safe");long elapsed=1_000_000;
                if(invalid.equals("deadline"))clock.advance(120);else if(invalid.equals("lease"))clock.advance(30);else if(invalid.equals("monotonic")){clock.advance(-60);elapsed=dispatch.remainingNanos()+1;}else if(invalid.equals("unknownUsage"))result=new com.jellyai.gateway.ModelGateway.Result(com.jellyai.gateway.ModelGateway.Kind.COMPLETE,"safe",null,com.jellyai.gateway.ModelGateway.Usage.unknown());else if(invalid.equals("epoch")||invalid.equals("source"))try(var c=db();var sql=c.createStatement()){sql.execute(invalid.equals("epoch")?"UPDATE settings SET epoch=2":"UPDATE evidence SET state='SUPPRESSED'");}
                boolean published=worker.finish(dispatch,result,elapsed);assertEquals(invalid.equals("unknownUsage"),published);var snapshot=service.snapshot(owner(),receipt.attemptId());
                if(invalid.equals("unknownUsage")){assertEquals("COMPLETED",snapshot.status());assertEquals("0|14000",scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));}
                else {assertEquals(invalid.equals("epoch")||invalid.equals("source")?"CANCELLED":"FAILED",snapshot.status());assertNull(snapshot.message());assertEquals("1",scalar("SELECT count(*) FROM message"));assertEquals("0",scalar("SELECT count(*) FROM turn WHERE selected_attempt IS NOT NULL"));assertEquals("0",scalar("SELECT reserved_units FROM usage_day"));}
            } finally {clearConversationFixture();}
        }
    }

    @Test @Order(21) void concurrentCancelAndFinishHaveOneTerminalWinnerWithoutQuotaDoubleCharge() throws Exception {
        for(int iteration=0;iteration<4;iteration++){
            var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var first=lifecycle(clock);var second=lifecycle(clock);
            try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
                var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic terminal race "+iteration).receipt();var dispatch=first.admit(first.claim(receipt.attemptId()).orElseThrow()).orElseThrow();var result=completed(dispatch,"synthetic winner");var gate=new java.util.concurrent.CyclicBarrier(2);
                var done=pool.submit(()->{gate.await(5,java.util.concurrent.TimeUnit.SECONDS);return first.finish(dispatch,result,1_000_000);});var cancel=pool.submit(()->{gate.await(5,java.util.concurrent.TimeUnit.SECONDS);second.cancel(owner(),receipt.attemptId());return true;});
                boolean published=done.get(10,java.util.concurrent.TimeUnit.SECONDS);assertTrue(cancel.get(10,java.util.concurrent.TimeUnit.SECONDS));var snapshot=service.snapshot(owner(),receipt.attemptId());assertEquals(published?"COMPLETED":"CANCELLED",snapshot.status());assertEquals(published?"2":"1",scalar("SELECT count(*) FROM message"));assertEquals(published?"1":"0",scalar("SELECT count(*) FROM turn WHERE selected_attempt IS NOT NULL"));long charge=dispatch.envelope().units()+result.usage().outputUnits();assertEquals("0|"+charge,scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));assertFalse(first.finish(dispatch,result,1_000_000));
            }finally{clearConversationFixture();}
        }
    }
    @Test @Order(22) void staleDispatchCannotPublishOrReconcileAndMissingLineageFailsClosed() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var worker=lifecycle(clock);
        try {
            var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic stale dispatch").receipt();var dispatch=worker.admit(worker.claim(receipt.attemptId()).orElseThrow()).orElseThrow();var result=completed(dispatch,"not yet committed");
            var stale=new com.jellyai.conversation.AttemptLifecycle.Dispatch(new com.jellyai.conversation.AttemptLifecycle.Claim(owner(),receipt.attemptId(),java.util.UUID.randomUUID()),dispatch.envelope(),dispatch.deadline(),dispatch.remainingNanos(),dispatch.reservationId());assertFalse(worker.finish(stale,result,1_000_000));assertEquals("RUNNING",service.snapshot(owner(),receipt.attemptId()).status());assertEquals("14000|0",scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));
            try(var c=db();var sql=c.createStatement()){sql.execute("DELETE FROM attempt_evidence");}
            assertThrows(IllegalStateException.class,()->worker.finish(dispatch,result,1_000_000));assertEquals("1",scalar("SELECT count(*) FROM message"));assertEquals("14000|0",scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));assertEquals("2",scalar("SELECT next_seq FROM timeline"));
        }finally{clearConversationFixture();}
    }

    @Test @Order(23) void manualRetryPinsFreshEpochDeadlineWithoutDuplicatingMessageOrEvidence() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var worker=lifecycle(clock);var sendId=java.util.UUID.randomUUID();var retryId=java.util.UUID.randomUUID();
        try {
            var initial=service.accept(owner(),sendId,"synthetic retry original").receipt();worker.cancel(owner(),initial.attemptId());clock.advance(130);
            try(var c=db();var sql=c.createStatement()){sql.execute("UPDATE settings SET epoch=2,auto_enabled=true");}
            var retry=service.retry(owner(),initial.turnId(),retryId);assertNotNull(retry,"Manual retry must create a fresh persisted attempt only");assertTrue(retry.created());assertEquals(initial.turnId(),retry.receipt().turnId());assertEquals(initial.userMessageId(),retry.receipt().userMessageId());assertNotEquals(initial.attemptId(),retry.receipt().attemptId());assertEquals("QUEUED",retry.receipt().status());
            assertEquals("2",scalar("SELECT count(*) FROM attempt"));assertEquals("1",scalar("SELECT count(*) FROM message"));assertEquals("1",scalar("SELECT count(*) FROM evidence"));assertEquals("2|2",scalar("SELECT t.next_seq||'|'||s.next_source_seq FROM timeline t JOIN settings s ON s.owner=t.owner"));assertEquals("false",scalar("SELECT auto_allowed_at_ingest::text FROM evidence"));
            assertEquals("2|120|jelly-canon-v1",scalar("SELECT epoch||'|'||extract(epoch from (deadline_at-created_at))::int||'|'||identity_version FROM attempt WHERE ordinal=2"));assertEquals(Long.toString(clock.instant().getEpochSecond()),scalar("SELECT extract(epoch from created_at)::bigint FROM attempt WHERE ordinal=2"));
            var replay=service.retry(owner(),initial.turnId(),retryId);assertFalse(replay.created());assertEquals(retry.receipt(),replay.receipt());assertEquals(initial.attemptId(),service.accept(owner(),sendId,"synthetic retry original").receipt().attemptId());
            assertEquals("GENERATION_BUSY",assertThrows(com.jellyai.conversation.ConversationFault.class,()->service.retry(owner(),initial.turnId(),java.util.UUID.randomUUID())).code());
            worker.cancel(owner(),retry.receipt().attemptId());try(var c=db();var sql=c.createStatement()){sql.execute("UPDATE evidence SET state='SUPPRESSED'");}
            assertEquals("INVALID_STATE",assertThrows(com.jellyai.conversation.ConversationFault.class,()->service.retry(owner(),initial.turnId(),java.util.UUID.randomUUID())).code());assertEquals(retry.receipt().attemptId(),service.retry(owner(),initial.turnId(),retryId).receipt().attemptId(),"History replay is not a new CURRENT_INPUT grant");
            try(var c=db();var sql=c.createStatement()){sql.execute("UPDATE evidence SET state='PURGED'");}
            assertEquals(404,assertThrows(com.jellyai.conversation.ConversationFault.class,()->service.retry(owner(),initial.turnId(),retryId)).status());
        } finally {clearConversationFixture();}
    }
    @Test @Order(24) void onlyLatestUnsuccessfulTurnCanRetryButOlderKeyedReplayStillWorks() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var worker=lifecycle(clock);
        try {
            var first=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic older turn").receipt();worker.cancel(owner(),first.attemptId());var retryId=java.util.UUID.randomUUID();var oldRetry=service.retry(owner(),first.turnId(),retryId);assertNotNull(oldRetry);worker.cancel(owner(),oldRetry.receipt().attemptId());
            service.accept(owner(),java.util.UUID.randomUUID(),"synthetic newer active turn");
            assertEquals("INVALID_STATE",assertThrows(com.jellyai.conversation.ConversationFault.class,()->service.retry(owner(),first.turnId(),java.util.UUID.randomUUID())).code());assertEquals(oldRetry.receipt().attemptId(),service.retry(owner(),first.turnId(),retryId).receipt().attemptId());
            assertEquals("3",scalar("SELECT count(*) FROM attempt"));assertEquals("2",scalar("SELECT count(*) FROM evidence"));assertEquals("2",scalar("SELECT count(*) FROM message"));
        } finally {clearConversationFixture();}
    }
    @Test @Order(25) void concurrentRetryDeduplicatesKeyAndRejectsDifferentKeyAsBusinessBusy() throws Exception {
        for(boolean same:java.util.List.of(true,false)){
            var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var worker=lifecycle(clock);
            try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
                var initial=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic retry race").receipt();worker.cancel(owner(),initial.attemptId());var retryId=java.util.UUID.randomUUID();var gate=new java.util.concurrent.CyclicBarrier(2);
                java.util.function.Function<java.util.UUID,Object> retry=id->{try{return service.retry(owner(),initial.turnId(),id);}catch(com.jellyai.conversation.ConversationFault failure){return failure;}};
                var a=pool.submit(()->{gate.await(5,java.util.concurrent.TimeUnit.SECONDS);return retry.apply(retryId);});var b=pool.submit(()->{gate.await(5,java.util.concurrent.TimeUnit.SECONDS);return retry.apply(same?retryId:java.util.UUID.randomUUID());});var one=a.get(10,java.util.concurrent.TimeUnit.SECONDS);var two=b.get(10,java.util.concurrent.TimeUnit.SECONDS);
                assertTrue(one!=null&&two!=null,"Every contender gets a persisted receipt or defined business rejection");
                if(same){var x=(com.jellyai.conversation.ConversationStore.Accepted)one;var y=(com.jellyai.conversation.ConversationStore.Accepted)two;assertEquals(x.receipt(),y.receipt());assertNotEquals(x.created(),y.created());}
                else{var values=java.util.List.of(one,two);assertEquals(1,values.stream().filter(com.jellyai.conversation.ConversationStore.Accepted.class::isInstance).count());var failure=(com.jellyai.conversation.ConversationFault)values.stream().filter(com.jellyai.conversation.ConversationFault.class::isInstance).findFirst().orElseThrow();assertEquals("GENERATION_BUSY",failure.code());}
                assertEquals("2",scalar("SELECT count(*) FROM attempt"));assertEquals("1",scalar("SELECT count(*) FROM evidence"));assertEquals("1",scalar("SELECT count(*) FROM message"));
            }finally{clearConversationFixture();}
        }
    }

    @Test @Order(26) void recoveryPreservesEligibleQueueButNeverRedispatchesRunningWork() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var original=lifecycle(clock);
        try {
            var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic coordinator restart").receipt();var restarted=lifecycle(clock);
            assertEquals(java.util.Optional.of(receipt.attemptId()),restarted.nextQueued(),"Eligible persisted queue is discoverable after coordinator restart");assertEquals(0,restarted.recover());assertEquals("QUEUED",service.snapshot(owner(),receipt.attemptId()).status());
            var dispatch=original.admit(original.claim(receipt.attemptId()).orElseThrow()).orElseThrow();clock.advance(10);assertEquals(0,restarted.recover());assertTrue(restarted.nextQueued().isEmpty());assertTrue(restarted.claim(receipt.attemptId()).isEmpty());assertEquals("RUNNING",service.snapshot(owner(),receipt.attemptId()).status());assertEquals("30",scalar("SELECT extract(epoch from (lease_until-created_at))::int FROM attempt"),"Recovery never renews or redispatches an orphaned RUNNING attempt");
            clock.advance(20);assertEquals(1,restarted.recover());assertEquals("FAILED",service.snapshot(owner(),receipt.attemptId()).status());assertEquals("LEASE_EXPIRED",service.snapshot(owner(),receipt.attemptId()).error().code());assertEquals("0|14000",scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));assertEquals(0,restarted.recover());assertEquals("1",scalar("SELECT reconciliation_version FROM attempt"));assertEquals("1",scalar("SELECT count(*) FROM attempt"));
            assertFalse(original.finish(dispatch,completed(dispatch,"late after recovery"),1_000_000));assertEquals("FAILED",service.snapshot(owner(),receipt.attemptId()).status());assertEquals("1",scalar("SELECT count(*) FROM message"));
            clearConversationFixture();
            var expired=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic expired queue recovery").receipt();clock.advance(120);assertEquals(1,restarted.recover());assertEquals("DEADLINE_EXCEEDED",service.snapshot(owner(),expired.attemptId()).error().code());assertTrue(restarted.nextQueued().isEmpty());assertEquals("0",scalar("SELECT count(*) FROM usage_day"));
        }finally{clearConversationFixture();}
    }
    @Test @Order(27) void certifiedRejectedHandoffReleasesReservationWithoutInvocationCharge() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var worker=lifecycle(clock);
        try {
            var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic never handed off").receipt();var dispatch=worker.admit(worker.claim(receipt.attemptId()).orElseThrow()).orElseThrow();worker.rejectDispatch(dispatch);
            assertEquals("FAILED",service.snapshot(owner(),receipt.attemptId()).status(),"Certified pre-handoff failure must become terminal");assertEquals("0|0",scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));assertEquals("RELEASED|0|1",scalar("SELECT reservation_state||'|'||charged_units||'|'||reconciliation_version FROM attempt"));
            worker.rejectDispatch(dispatch);assertFalse(worker.finish(dispatch,completed(dispatch,"impossible late result"),1_000_000));assertEquals("RELEASED|0|1",scalar("SELECT reservation_state||'|'||charged_units||'|'||reconciliation_version FROM attempt"));assertEquals("1",scalar("SELECT count(*) FROM message"));
        }finally{clearConversationFixture();}
    }
    @Test @Order(28) void quotaReconciliationFailureRollsBackWholePublication() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var worker=lifecycle(clock);
        try {
            var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic quota rollback").receipt();var dispatch=worker.admit(worker.claim(receipt.attemptId()).orElseThrow()).orElseThrow();var result=completed(dispatch,"synthetic result");
            try(var c=db();var sql=c.createStatement()){
                sql.execute("CREATE FUNCTION fixture_reject_reconcile() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'synthetic reconciliation rejection'; END $$");sql.execute("CREATE TRIGGER fixture_reject_reconcile BEFORE UPDATE OF reservation_state ON attempt FOR EACH ROW WHEN (NEW.reservation_state IS DISTINCT FROM OLD.reservation_state) EXECUTE FUNCTION fixture_reject_reconcile()");
            }
            try {assertThrows(org.springframework.dao.DataAccessException.class,()->worker.finish(dispatch,result,1_000_000));assertEquals("RUNNING",service.snapshot(owner(),receipt.attemptId()).status());assertEquals("14000|0",scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));assertEquals("1",scalar("SELECT count(*) FROM message"));assertEquals("0",scalar("SELECT count(*) FROM turn WHERE selected_attempt IS NOT NULL"));assertEquals("2",scalar("SELECT next_seq FROM timeline"));}
            finally{try(var c=db();var sql=c.createStatement()){sql.execute("DROP TRIGGER fixture_reject_reconcile ON attempt");sql.execute("DROP FUNCTION fixture_reject_reconcile()");}}
        }finally{clearConversationFixture();}
    }

    @Test @Order(29) void actualWorkerCallsGatewayOutsideTransactionAndCompletesOnlyOnce() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var lifecycle=lifecycle(clock);var calls=new java.util.concurrent.atomic.AtomicInteger();
        com.jellyai.gateway.ModelGateway gateway=(envelope,deadline,cancel)->{
            assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive(),"Gateway must never run in database transaction");calls.incrementAndGet();return new com.jellyai.gateway.ModelGateway.Result(com.jellyai.gateway.ModelGateway.Kind.COMPLETE,"synthetic actual worker",null,new com.jellyai.gateway.ModelGateway.Usage(com.jellyai.gateway.ModelGateway.UsageKind.KNOWN,envelope.units(),23));
        };
        try(var worker=new com.jellyai.conversation.ConversationWorker(lifecycle,gateway,Runnable::run)){
            var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic actual worker input").receipt();worker.tick();worker.tick();assertEquals(1,calls.get());assertEquals("COMPLETED",service.snapshot(owner(),receipt.attemptId()).status());assertEquals("2",scalar("SELECT count(*) FROM message"));
        }finally{clearConversationFixture();}
    }
    @Test @Order(30) void cancelledBeforeExecutorStartNeverInvokesGateway() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");var service=store(clock);var lifecycle=lifecycle(clock);var calls=new java.util.concurrent.atomic.AtomicInteger();var task=new java.util.concurrent.atomic.AtomicReference<Runnable>();
        com.jellyai.gateway.ModelGateway gateway=(envelope,deadline,cancel)->{calls.incrementAndGet();return new com.jellyai.gateway.ModelGateway.Result(com.jellyai.gateway.ModelGateway.Kind.COMPLETE,"late",null,com.jellyai.gateway.ModelGateway.Usage.unknown());};
        try(var worker=new com.jellyai.conversation.ConversationWorker(lifecycle,gateway,task::set)){
            var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic cancelled before invocation").receipt();worker.tick();assertNotNull(task.get());lifecycle.cancel(owner(),receipt.attemptId());task.get().run();assertEquals(0,calls.get(),"Terminal cancel must fence the actual gateway initiation");
            assertEquals("0|0",scalar("SELECT reserved_units||'|'||used_units FROM usage_day"),"Certified local cancellation before start releases the permit");
            assertEquals("CANCELLED",service.snapshot(owner(),receipt.attemptId()).status());assertEquals("1",scalar("SELECT count(*) FROM message"));
        }finally{clearConversationFixture();}
    }
    @Test @Order(31) void historyReturnsCommittedLatestPage() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");
        var service=store(clock);
        var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);
        var timelines=new com.jellyai.conversation.Timelines(org.springframework.jdbc.core.simple.JdbcClient.create(ds));
        var accounts=org.mockito.Mockito.mock(com.jellyai.account.Accounts.class);
        org.mockito.Mockito.when(accounts.identity(owner())).thenReturn(java.util.Optional.of(new com.jellyai.account.Accounts.Identity("Synthetic",1)));
        var api=new OwnerApi(accounts,timelines,null,null,null,false,java.time.Duration.ofMinutes(60));
        var auth=org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(owner(),null,java.util.List.of());
        try {
            for(int i=0;i<3;i++){
                var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic page "+i).receipt();
                lifecycle(clock).cancel(owner(),receipt.attemptId());
            }
            var page=(OwnerApi.History)api.history(auth,"2",null).getBody();
            assertEquals(2,page.items().size(),"Latest committed messages must be returned");
            assertEquals(java.util.List.of("synthetic page 1","synthetic page 2"),page.items().stream().map(i->i.text()).toList());
            assertTrue(page.items().stream().allMatch(i->i.attemptStatus().equals("CANCELLED") && i.citations().isEmpty()));
            assertNotNull(page.nextCursor());
            var older=(OwnerApi.History)api.history(auth,"2",page.nextCursor()).getBody();
            assertEquals(1,older.items().size());
            assertNull(older.nextCursor());
            assertThrows(IllegalArgumentException.class,()->api.history(auth,"2",page.nextCursor()+"x"));
            var cursor=page.nextCursor();
            var changed=(cursor.startsWith("A")?"B":"A")+cursor.substring(1);
            assertThrows(IllegalArgumentException.class,()->api.history(auth,"2",changed));
            var other=java.util.UUID.randomUUID();
            var jdbc=org.springframework.jdbc.core.simple.JdbcClient.create(ds);
            jdbc.sql("INSERT INTO account VALUES (?, 'fixture-paging', 'Other', 'fixture-hash', 'ACTIVE')").param(other).update();
            try {
                jdbc.sql("INSERT INTO timeline(id,owner) VALUES (?,?)").params(java.util.UUID.randomUUID(),other).update();
                var denied=assertThrows(com.jellyai.conversation.ConversationFault.class,()->timelines.history(other,20,cursor));
                assertEquals(404,denied.status());
            } finally {
                jdbc.sql("DELETE FROM timeline WHERE owner=?").param(other).update();
                jdbc.sql("DELETE FROM account WHERE id=?").param(other).update();
            }
            jdbc.sql("UPDATE timeline SET next_seq=next_seq+9 WHERE owner=?").param(owner()).update();
            for(int i=3;i<52;i++){
                var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic page "+i).receipt();
                lifecycle(clock).cancel(owner(),receipt.attemptId());
            }
            var newest=timelines.history(owner(),50,null);
            assertEquals(50,newest.items().size());
            var all=new java.util.ArrayList<>(timelines.history(owner(),50,newest.nextCursor()).items());
            all.addAll(newest.items());
            assertEquals(52,all.size());
            for(int i=0;i<52;i++) assertEquals("synthetic page "+i,all.get(i).text());
            assertEquals("52",scalar("SELECT count(*) FROM attempt WHERE status='CANCELLED'"));
        } finally {clearConversationFixture();}
    }
    @Test @Order(32) void cancellationCannotCommitBetweenFinalValidationAndHandoff() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");
        var service=store(clock);
        var lifecycle=org.mockito.Mockito.spy(lifecycle(clock));
        var checked=new CountDownLatch(1);
        var allowStart=new CountDownLatch(1);
        var entered=new CountDownLatch(1);
        var release=new CountDownLatch(1);
        var cancelling=new CountDownLatch(1);
        org.mockito.Mockito.doAnswer(invocation->{
            boolean valid=(boolean)invocation.callRealMethod();
            checked.countDown();
            assertTrue(allowStart.await(5,TimeUnit.SECONDS));
            return valid;
        }).when(lifecycle).renew(org.mockito.Mockito.any());
        com.jellyai.gateway.ModelGateway gateway=(request,deadline,cancel)->{
            entered.countDown();
            try { assertTrue(release.await(5,TimeUnit.SECONDS)); }
            catch(InterruptedException e){throw new AssertionError(e);}
            return new com.jellyai.gateway.ModelGateway.Result(com.jellyai.gateway.ModelGateway.Kind.CANCELLED,null,null,com.jellyai.gateway.ModelGateway.Usage.unknown());
        };
        try(var pool=Executors.newFixedThreadPool(2);
            var worker=new com.jellyai.conversation.ConversationWorker(lifecycle,gateway,Runnable::run)){
            var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic fence").receipt();
            var work=pool.submit(worker::tick);
            try {
                assertTrue(checked.await(4,TimeUnit.SECONDS));
                var cancellation=pool.submit(()->{cancelling.countDown();lifecycle.cancel(owner(),receipt.attemptId());});
                assertTrue(cancelling.await(2,TimeUnit.SECONDS));
                assertThrows(TimeoutException.class,()->cancellation.get(500,TimeUnit.MILLISECONDS),
                        "Cancel must not commit in the final validation to handoff gap");
                allowStart.countDown();
                assertTrue(entered.await(2,TimeUnit.SECONDS));
                cancellation.get(2,TimeUnit.SECONDS);
                assertEquals("CANCELLED",service.snapshot(owner(),receipt.attemptId()).status());
                assertEquals("0|14000",scalar("SELECT reserved_units||'|'||used_units FROM usage_day"));
            } finally {allowStart.countDown();release.countDown();work.get(5,TimeUnit.SECONDS);}
            assertEquals("1",scalar("SELECT count(*) FROM message"));
            assertEquals("1",scalar("SELECT reconciliation_version FROM attempt"));
        } finally {clearConversationFixture();}
    }

    @Test @Order(33) void historyRequiresExistingUnpurgedRootButAllowsSuppression() throws Exception {
        var clock=new MutableClock("2026-12-16T12:00:00Z");
        var service=store(clock);
        var life=lifecycle(clock);
        var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);
        var jdbc=org.springframework.jdbc.core.simple.JdbcClient.create(ds);
        var timelines=new com.jellyai.conversation.Timelines(jdbc);
        try {
            var receipt=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic history").receipt();
            var dispatch=life.admit(life.claim(receipt.attemptId()).orElseThrow()).orElseThrow();
            assertTrue(life.finish(dispatch,completed(dispatch,"synthetic answer"),1));
            jdbc.sql("UPDATE evidence SET state='SUPPRESSED' WHERE owner=?").param(owner()).update();
            assertEquals(2,timelines.history(owner(),20,null).items().size());
            jdbc.sql("UPDATE evidence SET state='PURGED' WHERE owner=?").param(owner()).update();
            assertTrue(timelines.history(owner(),20,null).items().isEmpty(),"Purged turn must not appear in history");
            clearConversationFixture();
            var second=service.accept(owner(),java.util.UUID.randomUUID(),"synthetic missing root").receipt();
            life.cancel(owner(),second.attemptId());
            jdbc.sql("DELETE FROM evidence WHERE owner=?").param(owner()).update();
            assertTrue(timelines.history(owner(),20,null).items().isEmpty(),"Missing history root fails closed");
        } finally {clearConversationFixture();}
    }
}
