package com.jellyai.account;

import java.nio.file.*;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Requires exclusive offline custody. A verifier must be independent of both restore files.
 * No dispatch evidence exists in this deployment, so there is deliberately no opening method. */
public final class ContainedRestore {
    private ContainedRestore(){}
    public record Head(UUID store,long records,String hash){}
    public interface Witness {
        Head current();
        void acknowledge(Head prior,Head next);
    }
    private static void require(boolean ok){
        if(!ok)throw new IllegalStateException("RESTORE_QUARANTINED");
    }
    public static Head inspect(UUID store,Path journal,Path watermark) throws java.io.IOException {
        new PrivacyJournal(journal,watermark).verify(store);
        var heads=Files.readAllLines(watermark);
        return new Head(store,heads.size()-1L,heads.getLast());
    }
    public static synchronized void reconcile(DataSource target,OfflineSnapshot.Header header,
            Path journal,Path watermark,Witness independent) throws java.io.IOException {
        var db=JdbcClient.create(target);
        require(header.snapshot().equals(db.sql("SELECT snapshot_id FROM public.s4_restore_quarantine")
            .query(UUID.class).single()));
        require(header.store().equals(db.sql("SELECT store_id FROM privacy_store").query(UUID.class).single()));
        require(db.sql("SELECT version FROM flyway_schema_history WHERE success ORDER BY installed_rank DESC LIMIT 1")
            .query(String.class).single().equals("29"));
        var current=inspect(header.store(),journal,watermark);
        require(current.equals(independent.current()));
        require(current.records()>=header.sequence());
        require(Files.readAllLines(watermark).get(Math.toIntExact(header.sequence())).equals(header.head()));
        var gate=new OwnerFence();
        try {
            var recovery=new PrivacyRecovery(target,gate,journal,watermark,phase->{});
            recovery.recover();
            var next=inspect(header.store(),journal,watermark);
            if(!current.equals(next)){
                require(next.records()==current.records()+1 &&
                    Files.readAllLines(journal).getLast().startsWith("ACK/"));
                independent.acknowledge(current,next);
            }
            require(next.equals(independent.current()));
            require(db.sql("""
                SELECT count(*) FROM privacy_receipt WHERE status<>'EFFECTIVE'
                  OR (operation='DELETE_HISTORY' AND purge<>'VERIFIED')
                """).query(Long.class).single()==0);
            require(db.sql("SELECT count(*) FROM privacy_receipt").query(Long.class).single()*2==next.records());
            require(db.sql("""
                SELECT count(*) FROM evidence e JOIN message m ON m.owner=e.owner AND m.id=e.message_id
                WHERE e.state='PURGED' AND coalesce(m.content,'')<>''
                """).query(Long.class).single()==0);
            require(inspect(header.store(),journal,watermark).equals(independent.current()));
        } finally { gate.startup(); }
    }
}
