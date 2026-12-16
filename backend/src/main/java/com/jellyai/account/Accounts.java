package com.jellyai.account;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class Accounts {
    private final JdbcClient jdbc;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final String dummyHash = encoder.encode(UUID.randomUUID().toString());

    public Accounts(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public static String normalizeUsername(String username) {
        if (username == null) throw new IllegalArgumentException("Invalid username");
        String result = username.strip().toLowerCase(Locale.ROOT);
        if (!result.matches("[a-z0-9][a-z0-9._-]{0,63}")) throw new IllegalArgumentException("Invalid username");
        return result;
    }

    public static void validatePassword(String password) {
        if (password == null || password.isBlank() || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Invalid password");
        }
    }

    public Optional<UUID> authenticate(String username, String password) {
        var credential = jdbc.sql("SELECT id, credential_hash, status FROM account WHERE username = ?")
                .param(username).query((rs, n) -> new Credential(rs.getObject(1, UUID.class),
                        rs.getString(2), "ACTIVE".equals(rs.getString(3)))).optional();
        boolean matches = encoder.matches(password, credential.map(Credential::hash).orElse(dummyHash));
        return matches ? credential.filter(Credential::active).map(Credential::id) : Optional.empty();
    }

    public Optional<Identity> identity(UUID id) {
        return jdbc.sql("""
                SELECT a.display_name, s.version FROM account a JOIN settings s ON s.owner = a.id
                WHERE a.id = ? AND a.status = 'ACTIVE'
                """).param(id).query((rs, n) -> new Identity(rs.getString(1), rs.getLong(2))).optional();
    }

    public Optional<UUID> existingAlphaOwner(String username) {
        var owners = jdbc.sql("SELECT id, username FROM account LIMIT 2")
                .query((rs, n) -> new Owner(rs.getObject(1, UUID.class), rs.getString(2))).list();
        if (owners.isEmpty()) return Optional.empty();
        if (owners.size() != 1 || !owners.getFirst().username().equals(username)) {
            throw new IllegalStateException("Provisioning cannot change the existing Alpha owner");
        }
        return Optional.of(owners.getFirst().id());
    }

    public UUID createOwner(String username, String displayName, String password) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO account VALUES (?, ?, ?, ?, 'ACTIVE')")
                .params(id, username, displayName, encoder.encode(password)).update();
        jdbc.sql("INSERT INTO settings (owner) VALUES (?)").param(id).update();
        return id;
    }

    public record Identity(String displayName, long settingsVersion) {}
    private record Credential(UUID id, String hash, boolean active) {}
    private record Owner(UUID id, String username) {}
}
