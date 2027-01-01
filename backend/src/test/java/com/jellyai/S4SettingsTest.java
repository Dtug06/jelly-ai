package com.jellyai;

import com.jellyai.account.*;
import com.jellyai.conversation.ConversationFault;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S4SettingsTest {
    @TempDir Path storage;
    static String patch(UUID id,long version,String fields){
        return "{\"requestId\":\""+id+"\",\"expectedVersion\":"+version+","+fields+"}";
    }
    static long version() throws Exception {return Long.parseLong(scalar("SELECT version FROM settings"));}
    @Test void atlas_settings_conflict() throws Exception {
        fixture();
        var fence=new OwnerFence();
        var fault=new AtomicReference<String>();
        var service=PrivacyRestoreTest.open(storage,fence,s->{if(s.equals(fault.get()))throw new IllegalStateException("synthetic stop");});
        service.initialize();
        var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(url,user,password);
        var legacy=FixturePolicy.open(ds,fence,java.time.Clock.systemUTC());
        long start=version();
        var gate=new CyclicBarrier(2);
        try(var pool=Executors.newFixedThreadPool(2)){
            var a=pool.submit(()->{
                gate.await(5,TimeUnit.SECONDS);
                try{legacy.settings(UUID.randomUUID(),start,true,true);return true;}
                catch(IllegalStateException e){assertEquals("VERSION_CONFLICT",e.getMessage());return false;}
            });
            var b=pool.submit(()->{
                gate.await(5,TimeUnit.SECONDS);
                try{FixturePolicy.profile(service,OWNER,patch(UUID.randomUUID(),start,"\"locale\":\"en-US\""));return true;}
                catch(ConversationFault e){assertEquals("VERSION_CONFLICT",e.code());return false;}
            });
            assertNotEquals(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS));
        }
        assertEquals(start+1,version());
        assertThrows(IllegalArgumentException.class,()->FixturePolicy.profile(service,OWNER,
            patch(UUID.randomUUID(),version(),"\"locale\":\"vi-VN\",\"locale\":\"en-US\"")));
        for(String phase:List.of("ARMED","INTENT","BEFORE_COMMIT","COMMIT","ACK","BEFORE_FINAL")){
            var active=PrivacyRestoreTest.open(storage,new OwnerFence(),s->{if(s.equals(fault.get()))throw new IllegalStateException("synthetic stop");});
            active.recover();
            var v=FixturePolicy.profile(active,OWNER,patch(UUID.randomUUID(),version(),"\"defaultArea\":\"Hanoi\""));
            long epoch=Long.parseLong(scalar("SELECT epoch FROM settings"));
            var id=UUID.randomUUID();
            String swap=patch(id,v,"\"defaultArea\":\"Da Nang\"");
            fault.set(phase);
            var stop=assertThrows(IllegalStateException.class,()->FixturePolicy.profile(active,OWNER,swap));
            assertEquals("synthetic stop",stop.getMessage());
            fault.set(null);
            var restart=PrivacyRestoreTest.open(storage,new OwnerFence(),s->{});
            restart.recover();
            restart.recover();
            if(phase.equals("ARMED")){
                assertEquals("Hanoi",scalar("SELECT area_ref FROM settings"));
                assertEquals(v,version());
                continue;
            }
            if(Set.of("INTENT","BEFORE_COMMIT").contains(phase)){
                assertNull(scalar("SELECT area_ref FROM settings"));
                assertEquals("RECONFIRM_REQUIRED",assertThrows(ConversationFault.class,()->FixturePolicy.profile(restart,OWNER,swap)).code());
                assertEquals("RECOVERED_RESTRICTIVE_ONLY",scalar("SELECT operation FROM policy_receipt WHERE request_id='"+id+"'"));
            }else{
                assertEquals("Da Nang",scalar("SELECT area_ref FROM settings"));
                assertEquals(v+1,FixturePolicy.profile(restart,OWNER,swap));
            }
            assertEquals("IDEMPOTENCY_CONFLICT",assertThrows(IllegalStateException.class,()->FixturePolicy.profile(restart,OWNER,
                patch(id,v,"\"defaultArea\":null"))).getMessage());
            assertEquals(v+1,version());
            assertEquals(Long.toString(epoch+1),scalar("SELECT epoch FROM settings"));
            assertEquals("0",scalar("SELECT count(*) FROM privacy_receipt WHERE status!='EFFECTIVE'"));
            String journal=Files.readString(storage.resolve("journal"));
            assertFalse(journal.contains("Hanoi")||journal.contains("Da Nang"));
        }
    }
}
