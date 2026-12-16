package com.jellyai;

import static org.junit.jupiter.api.Assertions.*;
import java.time.*;
import java.util.Optional;
import java.util.UUID;
import java.util.ArrayList;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class LoginThrottleTest {
    @Test
    void fifthFailureBlocksBothKeysUntilExpiry() {
        var clock = new TestClock();
        var throttle = new LoginThrottle(5, Duration.ofMinutes(15), Duration.ofMinutes(15), clock);
        for (int i = 0; i < 5; i++) {
            assertEquals(0, throttle.attempt("owner", "direct", Optional::empty).retryAfterSeconds());
        }
        assertEquals(900, throttle.attempt("owner", "other", () -> fail("Must not authenticate")).retryAfterSeconds());
        assertEquals(900, throttle.attempt("other", "direct", () -> fail("Must not authenticate")).retryAfterSeconds());
        clock.now = clock.now.plusSeconds(899).plusMillis(10);
        assertEquals(1, throttle.attempt("owner", "direct", () -> fail("Must not authenticate")).retryAfterSeconds());
        clock.now = clock.now.plusSeconds(1);
        UUID owner = UUID.randomUUID();
        assertEquals(owner, throttle.attempt("owner", "direct", () -> Optional.of(owner)).owner());
    }

    @Test
    void successClearsFailures() {
        var throttle = new LoginThrottle(2, Duration.ofMinutes(15), Duration.ofMinutes(15), new TestClock());
        throttle.attempt("owner", "direct", Optional::empty);
        throttle.attempt("owner", "direct", () -> Optional.of(UUID.randomUUID()));
        throttle.attempt("owner", "direct", Optional::empty);
        assertEquals(0, throttle.attempt("owner", "direct", Optional::empty).retryAfterSeconds());
        assertEquals(900, throttle.attempt("owner", "direct", () -> fail("Must not authenticate")).retryAfterSeconds());
    }

    private static class TestClock extends Clock {
        private Instant now = Instant.EPOCH;
        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(now, zone); }
    }

    @Test
    void concurrentFailuresCannotBypassLimit() throws Exception {
        var throttle = new LoginThrottle(5, Duration.ofMinutes(15), Duration.ofMinutes(15), new TestClock());
        var barrier = new CyclicBarrier(12);
        var checked = new AtomicInteger();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var results = new ArrayList<Future<LoginThrottle.Outcome>>();
            for (int i = 0; i < 12; i++) {
                results.add(pool.submit(() -> {
                    barrier.await(5, TimeUnit.SECONDS);
                    return throttle.attempt("owner", "direct", () -> {
                        checked.incrementAndGet();
                        return Optional.empty();
                    });
                }));
            }
            int blocked = 0;
            for (var result : results) {
                if (result.get(5, TimeUnit.SECONDS).retryAfterSeconds() > 0) blocked++;
            }
            assertEquals(5, checked.get());
            assertEquals(7, blocked);
        }
    }

    @Test
    void capacityFailsClosedAndExpiredFailuresFreeStorage() {
        var clock = new TestClock();
        var throttle = new LoginThrottle(5, Duration.ofMinutes(15), Duration.ofMinutes(15), clock);
        for (int i = 0; i < 2048; i++) {
            assertEquals(0, throttle.attempt("owner" + i, "direct" + i, Optional::empty).retryAfterSeconds());
        }
        assertEquals(900, throttle.attempt("new", "new", () -> fail("Capacity must fail closed")).retryAfterSeconds());
        clock.now = clock.now.plusSeconds(900);
        UUID owner = UUID.randomUUID();
        assertEquals(owner, throttle.attempt("new", "new", () -> Optional.of(owner)).owner());
    }
}
