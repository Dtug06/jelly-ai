import java.nio.file.*;
import java.time.*;
import java.util.*;
import javax.crypto.KeyGenerator;
import com.jellyai.account.OfflineSnapshot.Header;
class SnapshotRotationTest {
    public static void main(String[] args)throws Exception{
        if(args.length>1){
            var reopened=new SnapshotRotation(Path.of(args[0]));
            Instant at=Instant.parse("2026-12-01T00:00:00Z");
            var alarm=reopened.status(at.plusSeconds(90000));
            reopened.expire(at.plusSeconds(604800));
            boolean remaining=Files.exists(Path.of(args[1]));
            System.out.println("fresh JVM +25h="+alarm+" +168h ciphertext="+remaining);
            assert alarm==SnapshotRotation.Status.RPO_BREACH&&!remaining;
            return;
        }
        var probe=Files.createTempDirectory(Path.of(args[0]),"restart");
        var root=Files.createTempDirectory(Path.of(args[0]),"copies");
        var vault=new SnapshotRotation(root);
        var generator=KeyGenerator.getInstance("AES");
        generator.init(256);
        var key=generator.generateKey();
        Instant start=Instant.parse("2026-12-01T00:00:00Z");
        UUID store=UUID.randomUUID();
        byte[] payload="synthetic test only".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var older=new Header(UUID.randomUUID(),store,0,"a".repeat(64),start,1);
        var later=new Header(UUID.randomUUID(),store,0,"a".repeat(64),start.plusSeconds(43200),1);
        Path a=vault.capture(older,key,payload);
        Path sample=new SnapshotRotation(probe).capture(older,key,payload);
        var process=new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java").toString(),
            "-ea","-cp",System.getProperty("java.class.path"),"SnapshotRotationTest",probe.toString(),sample.toString())
            .inheritIO().start();
        assert process.waitFor()==0:"restart lost verified time or expiry";
        assert new SnapshotRotation(probe).status(start.plusSeconds(604801))==SnapshotRotation.Status.RPO_BREACH;
        vault=new SnapshotRotation(root);
        assert vault.status(start.plusSeconds(43200))==SnapshotRotation.Status.CAPTURE_DUE;
        assert vault.status(start.plusSeconds(43201))==SnapshotRotation.Status.MISSED_VERIFICATION;
        assert vault.status(start.plusSeconds(86401))==SnapshotRotation.Status.RPO_BREACH;
        Path b=vault.capture(later,key,payload);
        vault.expire(older.expires().minusMillis(1));
        assert Files.exists(a)&&Files.exists(b);
        vault.expire(older.expires());
        assert !Files.exists(a)&&Files.exists(b):"168h must remove expired managed ciphertext while retaining the next recovery point";
        var next=generator.generateKey();
        try{
            vault.rotate(older.expires(),2,generator.generateKey(),next);
            throw new AssertionError("Wrong custody key");
        }catch(java.security.GeneralSecurityException expected){assert Files.exists(b);}
        vault.rotate(older.expires(),2,key,next);
        Path changed=root.resolve(later.snapshot()+".2.enc");
        assert Files.exists(changed)&&!Files.exists(b);
        vault.expire(later.expires());
        assert !Files.exists(changed);
        var dir=Files.createTempDirectory(Path.of(args[0]),"rotation");
        var first=new SnapshotRotation(dir);
        Path old=first.capture(older,key,payload);
        first.capture(later,key,payload);
        Path ready=first.capture(new Header(older.snapshot(),store,0,older.head(),start,2),next,payload);
        var resumed=new SnapshotRotation(dir);
        resumed.rotate(start.plusSeconds(45000),2,key,next);
        assert Files.exists(ready)&&!Files.exists(old);
        assert new SnapshotRotation(dir).status(start.plusSeconds(129601))==SnapshotRotation.Status.RPO_BREACH;
        var index=dir.resolve("inventory.v1");
        var live=new SnapshotRotation(dir);
        byte[] saved=Files.readAllBytes(index);
        for(Path unexpected:List.of(dir.resolve("orphan.enc"),dir.resolve("inventory.tmp"))){
            Files.write(unexpected,new byte[2]);
            assert new SnapshotRotation(dir).status(start.plusSeconds(45000)).name().equals("QUARANTINE");
            Files.delete(unexpected);
        }
        Files.delete(index);
        assert live.status(start.plusSeconds(45000)).name().equals("QUARANTINE"):"live manager trusted missing index";
        assert new SnapshotRotation(dir).status(start.plusSeconds(45000)).name().equals("QUARANTINE");
        Files.writeString(index,"truncated");
        assert new SnapshotRotation(dir).status(start.plusSeconds(45000)).name().equals("QUARANTINE");
        Files.write(index,saved);
        Files.write(ready,new byte[1]);
        assert new SnapshotRotation(dir).status(start.plusSeconds(45000)).name().equals("QUARANTINE");
        System.out.println("PASS rotation resumed after first verified replacement, interrupted index, orphan, missing/corrupt inventory and damaged ciphertext quarantined");
        System.out.println("PASS synthetic custody 12h UTC due, missed and RPO alarms, 168h expiry, old key retained on failure, verified rotation preserves expiry");
    }
}
