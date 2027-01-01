package com.jellyai;

import com.jellyai.account.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S4RestoreTest {
    @TempDir Path vault;

    @BeforeAll static void setup() throws Exception {
        fixture();
        sql("UPDATE timeline SET next_seq=2");
    }

    @Test void staleSnapshotMustNotOpen() throws Exception {
        var source=new S104PostgresTest().ds();
        var service=PrivacyRestoreTest.open(vault,new OwnerFence(),phase->{});
        service.initialize();
        var log=vault.resolve("journal");
        var witness=vault.resolve("watermark");
        var config=new MockEnvironment().withProperty("jelly.privacy.journal",log.toString())
                .withProperty("jelly.privacy.watermark",witness.toString());
        var staleLog=Files.readAllBytes(log);
        var staleWitness=Files.readAllBytes(witness);
        var store=UUID.fromString(scalar("SELECT store_id FROM privacy_store"));
        new PrivacyRestoreTest().shared();
        var start=ContainedRestore.inspect(store,log,witness);
        var header=new OfflineSnapshot.Header(UUID.randomUUID(),store,start.records(),start.hash(),java.time.Instant.now(),1);
        var generator=javax.crypto.KeyGenerator.getInstance("AES");
        generator.init(256);
        var custody=generator.generateKey();
        var backupKey=generator.generateKey();
        var wrapper=javax.crypto.Cipher.getInstance("AESWrap");
        wrapper.init(javax.crypto.Cipher.WRAP_MODE,backupKey);
        var recoveryCopy=wrapper.wrap(custody);
        var instance=run(null,"ps","--no-trunc","-q","--filter",
                "label=com.jellyai.fixture-id="+UUID.fromString(System.getenv("JELLY_TEST_FIXTURE_ID")),
                "--filter","name=^/jelly-s1-03-verify$");
        String container=new String(instance).trim();
        assertTrue(container.matches("[0-9a-f]{64}"));
        String database=url.substring(url.lastIndexOf('/')+1);
        assertTrue(database.matches("jelly_fixture_[a-f0-9]{32}"));
        byte[] dump=run(null,"exec",container,"pg_dump","-U","postgres","-Fc","-d",database);
        byte[] archive=OfflineSnapshot.seal(header,custody,dump);
        Arrays.fill(dump,(byte)0);
        var encrypted=vault.resolve("snapshot.enc");
        Files.write(encrypted,archive,StandardOpenOption.CREATE_NEW);
        assertThrows(java.security.GeneralSecurityException.class,()->OfflineSnapshot.open(header,backupKey,archive,header.captured()));
        for(int i:new int[]{5,archive.length-1}){
            var damaged=archive.clone();
            damaged[i]^=1;
            assertThrows(java.security.GeneralSecurityException.class,()->OfflineSnapshot.open(header,custody,damaged,header.captured()));
        }
        assertEquals(OfflineSnapshot.Health.MISSED_VERIFICATION,OfflineSnapshot.health(header,header.captured().plusSeconds(43200)));
        assertEquals(OfflineSnapshot.Health.RPO_BREACH,OfflineSnapshot.health(header,header.captured().plusSeconds(86401)));
        assertThrows(java.security.GeneralSecurityException.class,()->OfflineSnapshot.open(header,custody,archive,header.expires()));
        var key=UUID.randomUUID();
        var plan=service.preview(OWNER,PrivacyRecovery.Action.DELETE_HISTORY,ROOT,1);
        service.apply(OWNER,key,plan.id());
        service.purge(OWNER,key);
        assertEquals("VERIFIED",service.receipt(OWNER,key).purge());
        var incident=java.time.Instant.now();
        long timer=System.nanoTime();
        var live=ContainedRestore.inspect(store,log,witness);
        // A synthetic independent register outside the rollback domain of either file.
        var authority=new ContainedRestore.Witness(){
            public ContainedRestore.Head current(){return live;}
            public void acknowledge(ContainedRestore.Head prior,ContainedRestore.Head next){fail("No pending ACK expected");}
        };
        var currentLog=Files.readAllBytes(log);
        var currentWitness=Files.readAllBytes(witness);
        String name="jelly_restore_"+UUID.randomUUID().toString().replace("-","");
        run(null,"exec",container,"createdb","-U","postgres","-T","template0",name);
        var target=new org.springframework.jdbc.datasource.DriverManagerDataSource(url.substring(0,url.lastIndexOf('/')+1)+name,user,password);
        var db=org.springframework.jdbc.core.simple.JdbcClient.create(target);
        assertEquals(0,db.sql("SELECT count(*) FROM pg_tables WHERE schemaname='public'").query(Integer.class).single());
        db.sql("CREATE TABLE public.s4_restore_quarantine(snapshot_id uuid PRIMARY KEY)").update();
        db.sql("INSERT INTO public.s4_restore_quarantine VALUES (?)").param(header.snapshot()).update();
        wrapper.init(javax.crypto.Cipher.UNWRAP_MODE,backupKey);
        var recovered=(javax.crypto.SecretKey)wrapper.unwrap(recoveryCopy,"AES",javax.crypto.Cipher.SECRET_KEY);
        var plain=OfflineSnapshot.open(header,recovered,Files.readAllBytes(encrypted),incident);
        try{run(plain,"exec","-i",container,"pg_restore","-U","postgres","--exit-on-error","--single-transaction","-d",name);}
        finally{Arrays.fill(plain,(byte)0);}
        Files.write(log,staleLog);
        Files.write(witness,staleWitness);
        assertEquals("ACTIVE",db.sql("SELECT state FROM evidence").query(String.class).single());
        var gate=new OwnerFence();
        var startup=new PrivacyStartup(target,gate,config);
        assertThrows(IllegalStateException.class,startup::afterSingletonsInstantiated,
            "Restored snapshot and matching stale local journal must never open serving or dispatch");
        assertThrows(IllegalStateException.class,()->gate.withOwner(OWNER,()->true));
        assertThrows(IllegalStateException.class,()->ContainedRestore.reconcile(target,header,log,witness,authority));
        Files.write(log,currentLog);
        assertThrows(IllegalStateException.class,()->ContainedRestore.reconcile(target,header,log,witness,authority));
        Files.write(witness,currentWitness);
        for(int i=0;i<2;i++){
            ContainedRestore.reconcile(target,header,log,witness,authority);
            assertEquals("PURGED",db.sql("SELECT state FROM evidence").query(String.class).single());
            assertEquals("",db.sql("SELECT content FROM message").query(String.class).single());
            assertEquals(0,db.sql("SELECT count(*) FROM memory_block WHERE state='ACTIVE'").query(Integer.class).single());
            assertEquals(1,db.sql("SELECT count(*) FROM privacy_receipt WHERE purge='VERIFIED'").query(Integer.class).single());
            assertThrows(IllegalStateException.class,()->new PrivacyStartup(target,new OwnerFence(),config).afterSingletonsInstantiated());
        }
        System.out.printf("PASS archive=%d bytes, synthetic data RPO=%d ms, contained recovery=%d ms, full dispatch closed%n",
            archive.length,java.time.Duration.between(header.captured(),incident).toMillis(),(System.nanoTime()-timer)/1000000);
    }
    private static byte[] run(byte[] input,String... args)throws Exception{
        var command=new ArrayList<>(List.of("docker"));
        command.addAll(Arrays.asList(args));
        var process=new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try(var out=process.getOutputStream()){if(input!=null)out.write(input);}
        byte[] result=process.getInputStream().readAllBytes();
        assertEquals(0,process.waitFor(),"isolated "+args[0]);
        return result;
    }
}