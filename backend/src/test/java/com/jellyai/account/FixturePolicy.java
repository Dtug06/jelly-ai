package com.jellyai.account;

import java.time.Clock;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

public final class FixturePolicy {
    public static PolicyActions open(DataSource source, OwnerFence fence, Clock clock) {
        var jdbc = JdbcClient.create(source);
        UUID owner = jdbc.sql("SELECT id FROM account WHERE status='ACTIVE'").query(UUID.class).single();
        return new PolicyActions(jdbc, new DataSourceTransactionManager(source), fence, clock, owner);
    }
}
