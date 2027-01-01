package com.jellyai;

import com.jellyai.account.*;
import com.jellyai.conversation.ConversationFault;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S4ReceiptTest {
    @TempDir Path storage;
    @Test void pendingOnlyAndLostAuthority() throws Exception {
        fixture();
        sql("UPDATE timeline SET next_seq=2");
        var key=UUID.randomUUID();
        var gate=new OwnerFence();
        var ds=new S104PostgresTest().ds();
        var service=PrivacyRestoreTest.open(storage,gate,phase->{
            if(phase.equals("COMMIT")){
                var result=FixturePolicy.status(ds,gate,OWNER,key);
                assertEquals(202,result.getStatusCode().value());
                var body=(Map<?,?>)result.getBody();
                assertEquals(Set.of("requestId","status","statusUrl","purgeStatus"),body.keySet());
                assertEquals("PENDING",body.get("status"));
                assertThrows(IllegalStateException.class,()->gate.withOwner(OWNER,()->true));
            }
        });
        service.initialize();
        var plan=service.preview(OWNER,PrivacyRecovery.Action.DELETE_HISTORY,ROOT,1);
        service.apply(OWNER,key,plan.id());
        UUID foreign=UUID.randomUUID();
        sql("INSERT INTO account SELECT '"+foreign+"','synthetic-other','Synthetic other',credential_hash,'ACTIVE' FROM account WHERE id='"+OWNER+"'");
        sql("ALTER TABLE evidence ADD CONSTRAINT synthetic_purge_retry CHECK(state <> 'PURGED')");
        assertThrows(org.springframework.dao.DataAccessException.class,()->service.purge(OWNER,key));
        assertEquals("PENDING",service.receipt(OWNER,key).purge());
        sql("ALTER TABLE evidence DROP CONSTRAINT synthetic_purge_retry");
        try(var scheduler=FixturePolicy.scheduled(ds,gate)){
            for(int i=0;i<60&&service.receipt(OWNER,key).purge().equals("PENDING");i++)Thread.sleep(100);
            assertEquals("VERIFIED",service.receipt(OWNER,key).purge(),"retry failed purge without user replay");
        }
        assertAll(
            ()->assertEquals(404,assertThrows(ConversationFault.class,()->FixturePolicy.status(ds,gate,OWNER,UUID.randomUUID())).status(),"missing"),
            ()->assertEquals(404,assertThrows(ConversationFault.class,()->FixturePolicy.status(ds,gate,foreign,key)).status(),"foreign"),
            ()->{
                var witness=storage.resolve("watermark");
                var original=Files.readAllBytes(witness);
                Files.writeString(witness,"broken\n");
                try{
                    var denied=assertThrows(ConversationFault.class,()->FixturePolicy.status(ds,gate,OWNER,key));
                    assertEquals(503,denied.status());
                }finally{Files.write(witness,original);}
            });
    }
}
