package com.jellyai;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import com.jellyai.conversation.ConversationStore;
import static com.jellyai.S104PostgresTest.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class S3AdmissionTest {
    final S104PostgresTest fixture = new S104PostgresTest();
    final MutableClock clock = new MutableClock();

    @BeforeAll static void migrate() throws Exception {
        fixtureThrough("17");
        Flyway.configure().dataSource(url,user,password).load().migrate();
        assertEquals("1",scalar("SELECT count(*) FROM evidence"));
    }

    ConversationStore offline() {
        try (var ctx = new AnnotationConfigApplicationContext()) {
            ctx.getEnvironment().getPropertySources().addFirst(new MapPropertySource(
                "synthetic", java.util.Map.of("jelly.s3.offline","true")));
            ctx.refresh();
            var store = fixture.store(clock);
            ctx.getAutowireCapableBeanFactory().autowireBean(store);
            return store;
        }
    }

    @Test void acceptanceBeforeWorker() throws Exception {
        sql("UPDATE timeline SET next_seq=2");
        var store = offline();
        var key = UUID.randomUUID();
        var receipt = store.accept(OWNER,key,"Synthetic weather").receipt();
        assertEquals("QUEUED",receipt.status());
        assertEquals("56000",scalar("SELECT coalesce(sum(reserved_units),0) FROM usage_day WHERE day_utc=(clock_timestamp() AT TIME ZONE 'UTC')::date"));
        assertEquals(receipt,store.accept(OWNER,key,"Synthetic weather").receipt());
        assertEquals("56000",scalar("SELECT sum(reserved_units) FROM usage_day"));
    }
}
