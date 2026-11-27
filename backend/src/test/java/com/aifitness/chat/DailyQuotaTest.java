package com.aifitness.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class DailyQuotaTest {

    private static final UUID USER = UUID.randomUUID();
    // 23:30 a Roma (ora solare, UTC+1): mancano 30 minuti alla mezzanotte.
    private static final Instant LATE = Instant.parse("2026-11-27T22:30:00Z");

    @Test
    void countsDownAndStopsAtTheLimit() {
        DailyQuota quota = new DailyQuota(2);
        assertEquals(1, quota.reserve(USER, LATE));
        assertEquals(0, quota.reserve(USER, LATE));

        DailyQuota.LimitReachedException e = assertThrows(DailyQuota.LimitReachedException.class,
            () -> quota.reserve(USER, LATE));
        assertEquals(1800, e.retryAfterSeconds());
        // Il tentativo rifiutato non consuma: dopo una restituzione si può di nuovo.
        quota.release(USER, LATE);
        assertEquals(0, quota.reserve(USER, LATE));
    }

    @Test
    void resetsAtMidnightInRomeAndIsPerUser() {
        DailyQuota quota = new DailyQuota(1);
        quota.reserve(USER, LATE);
        assertThrows(DailyQuota.LimitReachedException.class, () -> quota.reserve(USER, LATE));

        assertEquals(0, quota.reserve(UUID.randomUUID(), LATE));
        assertEquals(0, quota.reserve(USER, LATE.plusSeconds(1800))); // mezzanotte a Roma
    }
}
