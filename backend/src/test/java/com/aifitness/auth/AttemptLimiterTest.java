package com.aifitness.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class AttemptLimiterTest {

    /** Orologio spostabile a mano. */
    static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-12-01T10:00:00Z");

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @Test
    void blocksAfterTheLimitUntilTheOldestAttemptLeavesTheWindow() {
        MutableClock clock = new MutableClock();
        AttemptLimiter limiter = new AttemptLimiter(clock);
        Duration window = Duration.ofMinutes(15);

        for (int i = 0; i < 3; i++) {
            assertFalse(limiter.blockedFor("k", 3, window).isPresent());
            limiter.record("k", window);
            clock.now = clock.now.plusSeconds(60);
        }
        // 3 tentativi alle 10:00, 10:01, 10:02; ora sono le 10:03: si sblocca alle 10:15.
        assertEquals(12 * 60 + 1, limiter.blockedFor("k", 3, window).getAsLong());
        assertFalse(limiter.blockedFor("altra-chiave", 3, window).isPresent());

        clock.now = Instant.parse("2026-12-01T10:15:01Z");
        assertFalse(limiter.blockedFor("k", 3, window).isPresent());

        limiter.record("k", window);
        limiter.record("k", window);
        assertTrue(limiter.blockedFor("k", 3, window).isPresent());
        limiter.reset("k");
        assertFalse(limiter.blockedFor("k", 3, window).isPresent());
    }

    @Test
    void tokensAreRandomAndOnlyTheHashIsStored() {
        String a = Tokens.random();
        assertEquals(43, a.length());
        assertFalse(a.equals(Tokens.random()));
        assertEquals(64, Tokens.hash(a).length());
        assertEquals(Tokens.hash(a), Tokens.hash(a));
    }

    @Test
    void accessTokensIssuedBeforeAPasswordChangeAreRevoked() {
        Instant changed = Instant.parse("2026-12-01T10:00:00.700Z");
        assertFalse(SessionValidityConfig.revoked(null, Instant.parse("2020-01-01T00:00:00Z")));
        assertTrue(SessionValidityConfig.revoked(changed, Instant.parse("2026-12-01T09:59:59Z")));
        // Stesso secondo: il token emesso subito dopo il cambio resta valido.
        assertFalse(SessionValidityConfig.revoked(changed, Instant.parse("2026-12-01T10:00:00Z")));
    }
}
