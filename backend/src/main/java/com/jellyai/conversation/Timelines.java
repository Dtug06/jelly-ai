package com.jellyai.conversation;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class Timelines {
    private final JdbcClient jdbc;

    public Timelines(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void createFor(UUID owner) {
        jdbc.sql("INSERT INTO timeline (id, owner) VALUES (?, ?)").params(UUID.randomUUID(), owner).update();
    }

    public boolean existsFor(UUID owner) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM timeline WHERE owner = ?)")
                .param(owner).query(Boolean.class).single();
    }
}
