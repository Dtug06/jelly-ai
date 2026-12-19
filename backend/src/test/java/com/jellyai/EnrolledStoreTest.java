package com.jellyai;

import com.jellyai.account.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="JELLY_TEST_DB_URL",matches=".+")
class EnrolledStoreTest {
    @TempDir Path dir;
    @Test void provisionEnrolledStore() throws Exception {
        assertEquals(0,new ProcessBuilder("node","src/test/s1-03-fixture-check.mjs").inheritIO().start().waitFor());
        var ds=new org.springframework.jdbc.datasource.DriverManagerDataSource(System.getenv("JELLY_TEST_DB_URL"),
            System.getenv("JELLY_TEST_DB_USER"),System.getenv("JELLY_TEST_DB_PASSWORD"));
        org.flywaydb.core.Flyway.configure().dataSource(ds).load().migrate();
        var env=new org.springframework.mock.env.MockEnvironment()
            .withProperty("jelly.privacy.journal",dir.resolve("log").toString())
            .withProperty("jelly.privacy.watermark",dir.resolve("head").toString());
        env.setActiveProfiles("local","synthetic-memory","provision-owner");
        assertDoesNotThrow(()->new PrivacyStartup(ds,new OwnerFence(),env).afterSingletonsInstantiated(),
            "explicit local provisioning enrolls an empty store");
        java.nio.file.Files.delete(dir.resolve("head"));
        assertThrows(IllegalStateException.class,()->new PrivacyStartup(ds,new OwnerFence(),env).afterSingletonsInstantiated());
    }
}
