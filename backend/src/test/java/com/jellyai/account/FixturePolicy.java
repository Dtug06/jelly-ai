package com.jellyai.account;

import java.time.Clock;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

public final class FixturePolicy {
    @org.springframework.scheduling.annotation.EnableScheduling
    static class Scheduling {}
    public static org.springframework.context.annotation.AnnotationConfigApplicationContext scheduled(DataSource ds,OwnerFence gate){
        var context=new org.springframework.context.annotation.AnnotationConfigApplicationContext();
        context.setEnvironment(new org.springframework.mock.env.MockEnvironment()
            .withProperty("jelly.privacy.journal","synthetic").withProperty("jelly.privacy.watermark","synthetic"));
        context.getEnvironment().setActiveProfiles("synthetic-memory");
        context.register(Scheduling.class);
        context.registerBean(OwnerMemoryApi.class,()->new OwnerMemoryApi(JdbcClient.create(ds),gate,
            new DataSourceTransactionManager(ds),Clock.systemUTC()));
        context.refresh();
        context.getBean(OwnerMemoryApi.class);
        return context;
    }
    public static org.springframework.http.ResponseEntity<?> status(DataSource ds,OwnerFence gate,UUID owner,UUID request){
        var controller=new OwnerMemoryApi(JdbcClient.create(ds),gate,new DataSourceTransactionManager(ds),Clock.systemUTC());
        return controller.receipt(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
            owner,null,java.util.List.of()),request.toString());
    }
    public static long profile(PrivacyRecovery service,UUID owner,String body){
        return service.profile(owner,AccountSettings.parse(body.getBytes(java.nio.charset.StandardCharsets.UTF_8)),Clock.systemUTC()).version();
    }
    public static PolicyActions open(DataSource source, OwnerFence fence, Clock clock) {
        var jdbc = JdbcClient.create(source);
        UUID owner = jdbc.sql("SELECT id FROM account WHERE status='ACTIVE'").query(UUID.class).single();
        return new PolicyActions(jdbc, new DataSourceTransactionManager(source), fence, clock, owner);
    }
}
