package com.jellyai;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class LoginThrottle {
    private static final int MAX_KEYS = 4096;
    private final Map<String, Counter> counters = new HashMap<>();
    private final int limit;
    private final Duration window;
    private final Duration block;
    private final Clock clock;

    LoginThrottle(@Value("${jelly.auth.max-failures:5}") int limit,
                  @Value("${jelly.auth.failure-window:PT15M}") Duration window,
                  @Value("${jelly.auth.block-duration:PT15M}") Duration block,
                  Clock clock) {
        if (limit < 1 || window.isZero() || window.isNegative() || block.isZero() || block.isNegative()) {
            throw new IllegalArgumentException("Invalid throttle configuration");
        }
        this.limit = limit;
        this.window = window;
        this.block = block;
        this.clock = clock;
    }

    synchronized Outcome attempt(String username, String address, Supplier<Optional<UUID>> authenticate) {
        Instant now = clock.instant();
        counters.values().removeIf(counter -> !counter.expiresAt().isAfter(now));
        var keys = List.of("user:" + username, "client:" + address);
        Instant blockedUntil = now;
        for (String key : keys) {
            Counter counter = counters.get(key);
            if (counter != null && counter.blocked() && counter.expiresAt().isAfter(blockedUntil)) {
                blockedUntil = counter.expiresAt();
            }
        }
        if (blockedUntil.isAfter(now)) {
            Duration remaining = Duration.between(now, blockedUntil);
            return new Outcome(null, remaining.toSeconds() + (remaining.getNano() == 0 ? 0 : 1));
        }
        long newKeys = keys.stream().filter(key -> !counters.containsKey(key)).count();
        if (counters.size() + newKeys > MAX_KEYS) {
            Instant earliest = counters.values().stream().map(Counter::expiresAt)
                    .min(Instant::compareTo).orElse(now);
            Duration remaining = Duration.between(now, earliest);
            return new Outcome(null, Math.max(1, remaining.toSeconds() + (remaining.getNano() == 0 ? 0 : 1)));
        }

        Optional<UUID> owner = authenticate.get();
        if (owner.isPresent()) {
            keys.forEach(counters::remove);
            return new Outcome(owner.get(), 0);
        }
        for (String key : keys) {
            Counter previous = counters.getOrDefault(key, new Counter(0, now.plus(window), false));
            int failures = previous.failures() + 1;
            boolean blocked = failures >= limit;
            counters.put(key, new Counter(failures, blocked ? now.plus(block) : previous.expiresAt(), blocked));
        }
        return new Outcome(null, 0);
    }

    record Outcome(UUID owner, long retryAfterSeconds) {}
    private record Counter(int failures, Instant expiresAt, boolean blocked) {}
}
