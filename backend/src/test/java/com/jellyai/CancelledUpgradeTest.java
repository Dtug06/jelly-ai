package com.jellyai;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.junit.jupiter.api.Assertions.*;
import static com.jellyai.S104PostgresTest.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class CancelledUpgradeTest {
    @Test void repairLegacyReservation() throws Exception {
        fixtureThrough("13");
        sql("""
            INSERT INTO memory_job(id,owner,source_id,source_seq,kind,state,outcome,reason,
                epoch,source_revision,expected_cursor,observed_at,message_id,created_at,updated_at,request_id,payload_digest)
            SELECT gen_random_uuid(),owner,id,source_seq,'EXPLICIT','COMPLETED','SKIP','CANCELLED',
                1,1,0,observed_at,message_id,now(),now(),gen_random_uuid(),repeat('0',64) FROM evidence;
            INSERT INTO memory_usage_day SELECT owner,current_date,1,10000,0 FROM settings;
            INSERT INTO memory_call(owner,job_id,ordinal,call_ordinal,day_utc,state,input_bytes)
                SELECT owner,id,1,1,current_date,'RESERVED',100 FROM memory_job;
            """);
        assertEquals("RESERVED",scalar("SELECT state FROM memory_call"));
        var upgrade=Flyway.configure().dataSource(url,user,password).load();
        upgrade.migrate();
        upgrade.migrate();
        assertEquals("CONSERVATIVE|10000",scalar("SELECT state||'|'||charged_bytes FROM memory_call"));
        assertEquals("1|0|10000",scalar("SELECT slots||'|'||reserved_bytes||'|'||charged_bytes FROM memory_usage_day"));
        assertEquals("0",scalar("SELECT count(*) FROM memory_block"));
        assertEquals("1",scalar("SELECT count(*) FROM memory_job WHERE reason='CANCELLED'"));
    }
}
