package com.jellyai;

import com.jellyai.account.Accounts;
import com.jellyai.conversation.Timelines;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class OwnerProvisioning {
    private final JdbcClient jdbc;
    private final Accounts accounts;
    private final Timelines timelines;

    OwnerProvisioning(JdbcClient jdbc, Accounts accounts, Timelines timelines) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.timelines = timelines;
    }

    @Transactional
    public void provision(String rawUsername, String displayName, String password) {
        String username = Accounts.normalizeUsername(rawUsername);
        Accounts.validatePassword(password);
        if (displayName == null || displayName.isBlank() || displayName.length() > 120) {
            throw new IllegalArgumentException("Invalid display name");
        }
        // One lock for the Alpha provisioning policy across processes using this DB.
        jdbc.sql("SELECT pg_advisory_xact_lock(741374, 1)").query((rs, row) -> true).single();
        var existing = accounts.existingAlphaOwner(username);
        if (existing.isPresent()) {
            var owner = existing.get();
            if (accounts.identity(owner).isEmpty() || !timelines.existsFor(owner)) {
                throw new IllegalStateException("Owner state requires operator repair");
            }
            return;
        }
        timelines.createFor(accounts.createOwner(username, displayName, password));
    }
}
