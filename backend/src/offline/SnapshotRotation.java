import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import javax.crypto.SecretKey;
import com.jellyai.account.OfflineSnapshot;
import com.jellyai.account.OfflineSnapshot.Header;
import static java.nio.file.StandardOpenOption.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Single operator, dedicated trusted directory. Integrity checks detect torn or missing
 * copies. Custody and rollback protection are external to this offline inventory. */
final class SnapshotRotation {
    private record Copy(Header header,String digest) {}
    private final Map<Path,Copy> retained=new LinkedHashMap<>();
    private final Path root,index,temp;
    private Instant lastVerified;
    private String inventoryHash;
    private Path removing;
    private boolean uncertain;
    private static String hash(byte[] bytes)throws Exception{
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
    private Path path(Header h){return root.resolve(h.snapshot()+"."+h.keyVersion()+".enc");}
    SnapshotRotation(Path root){
        this.root=root;
        index=root.resolve("inventory.v1");
        temp=root.resolve("inventory.tmp");
        try {
            if(Files.exists(index,LinkOption.NOFOLLOW_LINKS))load();
            checkFiles();
            // A durable delete marker authorizes completing just this retirement.
            if(removing!=null)completeRemoval();
        }catch(Exception invalid){uncertain=true;}
    }
    private void load()throws Exception{
        if(!Files.isRegularFile(index,LinkOption.NOFOLLOW_LINKS))throw new IOException();
        String contents=Files.readString(index);
        inventoryHash=hash(contents.getBytes(UTF_8));
        String[] parts=contents.split("\n",2);
        if(!hash(parts[1].getBytes(UTF_8)).equals(parts[0]))throw new IOException();
        var lines=parts[1].lines().iterator();
        lastVerified=Instant.parse(lines.next());
        while(lines.hasNext()){
            String[] v=lines.next().split(" ");
            var h=new Header(UUID.fromString(v[0]),UUID.fromString(v[1]),Long.parseLong(v[2]),
                v[3],Instant.parse(v[4]),Integer.parseInt(v[5]));
            if(v.length!=8||h.captured().isAfter(lastVerified)||!v[6].matches("[0-9a-f]{64}")||
               retained.put(path(h),new Copy(h,v[6]))!=null)throw new IOException();
            if(v[7].equals("REMOVE")&&removing==null)removing=path(h);
            else if(!v[7].equals("VERIFIED"))throw new IOException();
        }
    }
    private void checkFiles()throws Exception{
        if(uncertain)throw new IOException("QUARANTINE");
        if(inventoryHash==null ? !Files.notExists(index,LinkOption.NOFOLLOW_LINKS)
                : !Files.isRegularFile(index,LinkOption.NOFOLLOW_LINKS) ||
                  !inventoryHash.equals(hash(Files.readAllBytes(index))))throw new IOException("INVENTORY_CHANGED");
        try(var paths=Files.list(root)){
            if(paths.anyMatch(p->!p.equals(index)&&!retained.containsKey(p)))throw new IOException("ORPHAN");
        }
        for(var entry:retained.entrySet()){
            Path p=entry.getKey();
            if(p.equals(removing)&&Files.notExists(p,LinkOption.NOFOLLOW_LINKS))continue;
            if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||
               !hash(Files.readAllBytes(p)).equals(entry.getValue().digest()))throw new IOException("CORRUPT");
        }
    }
    private static void durable(Path p,byte[] data)throws IOException{
        try(var file=FileChannel.open(p,CREATE_NEW,WRITE)){
            var buffer=java.nio.ByteBuffer.wrap(data);
            while(buffer.hasRemaining())file.write(buffer);
            file.force(true);
        }
    }
    private void persist()throws Exception{
        StringBuilder body=new StringBuilder().append(lastVerified).append('\n');
        retained.forEach((p,c)->{
            Header h=c.header();
            body.append(String.join(" ",h.snapshot().toString(),h.store().toString(),
                Long.toString(h.sequence()),h.head(),h.captured().toString(),Integer.toString(h.keyVersion()),
                c.digest(),p.equals(removing)?"REMOVE":"VERIFIED")).append('\n');
        });
        byte[] encoded=(hash(body.toString().getBytes(UTF_8))+"\n"+body).getBytes(UTF_8);
        durable(temp,encoded);
        Files.move(temp,index,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        inventoryHash=hash(encoded);
    }
    Path capture(Header header,SecretKey key,byte[] dump)throws Exception{
        checkFiles();
        Path p=path(header);
        byte[] sealed=OfflineSnapshot.seal(header,key,dump);
        uncertain=true;
        durable(p,sealed);
        byte[] data=Files.readAllBytes(p);
        byte[] verified=OfflineSnapshot.open(header,key,data,header.captured());
        try {
            if(!MessageDigest.isEqual(verified,dump))throw new IllegalStateException("VERIFY_FAILED");
        } finally { Arrays.fill(verified,(byte)0); }
        retained.put(p,new Copy(header,hash(data)));
        if(lastVerified==null||lastVerified.isBefore(header.captured()))lastVerified=header.captured();
        persist();
        uncertain=false;
        return p;
    }
    enum Status { CURRENT, CAPTURE_DUE, MISSED_VERIFICATION, RPO_BREACH, QUARANTINE }
    Status status(Instant now){
        try{checkFiles();}catch(Exception invalid){return Status.QUARANTINE;}
        if(lastVerified==null)return Status.RPO_BREACH;
        if(now.isBefore(lastVerified))throw new IllegalStateException("CLOCK_UNVERIFIED");
        if(now.isAfter(lastVerified.plus(Duration.ofDays(1))))return Status.RPO_BREACH;
        Instant due=Instant.ofEpochSecond((Math.floorDiv(lastVerified.getEpochSecond(),43200)+1)*43200);
        return now.isBefore(due)?Status.CURRENT:now.equals(due)?Status.CAPTURE_DUE:Status.MISSED_VERIFICATION;
    }
    private void retire(Path p)throws Exception{
        uncertain=true;
        removing=p;
        persist();
        completeRemoval();
        uncertain=false;
    }
    private void completeRemoval()throws Exception{
        Files.deleteIfExists(removing);
        retained.remove(removing);
        removing=null;
        persist();
    }
    void expire(Instant now)throws Exception{
        checkFiles();
        for(var entry:Map.copyOf(retained).entrySet()){
            if(OfflineSnapshot.health(entry.getValue().header(),now)==OfflineSnapshot.Health.EXPIRED)
                retire(entry.getKey());
        }
    }
    void rotate(Instant now,int version,SecretKey oldKey,SecretKey replacement)throws Exception{
        expire(now);
        var prior=Map.copyOf(retained);
        for(var entry:prior.entrySet()){
            Header h=entry.getValue().header();
            if(h.keyVersion()>version)throw new IllegalArgumentException();
            boolean ready=h.keyVersion()==version;
            byte[] dump=OfflineSnapshot.open(h,ready?replacement:oldKey,Files.readAllBytes(entry.getKey()),now);
            try {
                if(ready)continue;
                var updated=new Header(h.snapshot(),h.store(),h.sequence(),h.head(),h.captured(),version);
                if(!prior.containsKey(path(updated)))capture(updated,replacement,dump);
                else {
                    byte[] existing=OfflineSnapshot.open(updated,replacement,Files.readAllBytes(path(updated)),now);
                    try{if(!MessageDigest.isEqual(existing,dump))throw new IOException("MISMATCH");}
                    finally{Arrays.fill(existing,(byte)0);}
                }
            }finally{Arrays.fill(dump,(byte)0);}
        }
        for(var entry:prior.entrySet())if(entry.getValue().header().keyVersion()<version)retire(entry.getKey());
    }
}
