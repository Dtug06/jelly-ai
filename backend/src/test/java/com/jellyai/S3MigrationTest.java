package com.jellyai;

import java.util.ArrayList;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3MigrationTest {
    @Test void populatedUpgradeAndEmptyInstall() throws Exception {
        fixtureThrough("17");
        assertEquals("17",scalar("SELECT max(version::int) FROM flyway_schema_history WHERE success"));
        sql("UPDATE timeline SET next_seq=2");
        sql("INSERT INTO usage_day(owner,day_utc,used_units) SELECT id,'2026-12-18',2300 FROM account");
        var legacy=new S104PostgresTest();
        var clock=new MutableClock();
        var queued=legacy.store(clock).accept(OWNER,UUID.randomUUID(),"Synthetic legacy input").receipt();
        var tables=new ArrayList<String>();
        try(var conn=db();var stmt=conn.createStatement()){
            try(var rows=stmt.executeQuery("""
                SELECT tablename FROM pg_tables
                WHERE schemaname='public' AND tablename<>'flyway_schema_history'
                """)){
                while(rows.next()){
                    String name=rows.getString(1);
                    assertTrue(name.matches("[a-z][a-z0-9_]+"));
                    tables.add(name);
                }
            }
            assertTrue(tables.containsAll(java.util.List.of("attempt","usage_day","message","evidence")));
            for(String name:tables){
                stmt.execute("CREATE TEMP TABLE before_"+name+" AS SELECT to_jsonb(r) AS item FROM public."+name+" r");
            }
            var upgrade=Flyway.configure().dataSource(url,user,password).load();
            upgrade.migrate();
            upgrade.validate();
            assertEquals(0,upgrade.migrate().migrationsExecuted);
            for(String name:tables){
                String after="SELECT to_jsonb(r) FROM public."+name+" r";
                String before="SELECT item FROM before_"+name;
                try(var rows=stmt.executeQuery("SELECT NOT EXISTS(("+after+" EXCEPT ALL "+before+
                        ") UNION ALL ("+before+" EXCEPT ALL "+after+"))")){
                    assertTrue(rows.next());
                    assertTrue(rows.getBoolean(1),name);
                }
            }
        }
        assertEquals("0",scalar("SELECT count(*) FROM offline_chat_hold"));
        assertEquals("0",scalar("SELECT count(*) FROM offline_call"));
        legacy.lifecycle(clock).cancel(OWNER,queued.attemptId());
        assertEquals("CANCELLED",legacy.store(clock).snapshot(OWNER,queued.attemptId()).status());
        assertEquals("2300",scalar("SELECT used_units+reserved_units FROM usage_day"));

        var empty=Flyway.configure().dataSource(url,user,password).schemas("fresh_install").load();
        empty.migrate();
        empty.validate();
        assertEquals("0",scalar("SELECT count(*) FROM fresh_install.account"));
        assertEquals("0",scalar("SELECT count(*) FROM fresh_install.offline_call"));
        assertEquals(scalar("SELECT max(version::int) FROM flyway_schema_history"),
            scalar("SELECT max(version::int) FROM fresh_install.flyway_schema_history"));
    }
}
