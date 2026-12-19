package com.jellyai.account;

import java.nio.file.Path;
import javax.sql.DataSource;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Before scheduler and HTTP startup. Legacy stores have no privacy enrollment or enabled mutations. */
@Component
public final class PrivacyStartup implements SmartInitializingSingleton {
    private final DataSource source;
    private final OwnerFence fence;
    private final Environment config;

    public PrivacyStartup(DataSource source,OwnerFence fence,Environment config){
        this.source=source;
        this.fence=fence;
        this.config=config;
    }

    @Override public void afterSingletonsInstantiated(){
        var log=config.getProperty("jelly.privacy.journal");
        var witness=config.getProperty("jelly.privacy.watermark");
        if(log==null && witness==null && JdbcClient.create(source)
                .sql("SELECT count(*) FROM privacy_store").query(Integer.class).single()==0)return;
        fence.startup();
        if(log==null||witness==null)throw new IllegalStateException("INDEPENDENT_STORE_REQUIRED");
        var service=new PrivacyRecovery(source,fence,Path.of(log),Path.of(witness),phase->{});
        if(config.matchesProfiles("local & synthetic-memory & provision-owner")
                &&JdbcClient.create(source).sql("""
                    SELECT NOT EXISTS(SELECT 1 FROM privacy_store) AND NOT EXISTS(SELECT 1 FROM account)
                    AND NOT EXISTS(SELECT 1 FROM privacy_receipt)
                    """).query(Boolean.class).single()){
            service.initialize();
        }else service.recover();
    }
}
