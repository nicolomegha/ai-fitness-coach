package com.aifitness.chat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import com.aifitness.usage.UsageStore;

/**
 * Limite giornaliero di richieste per utente, per proteggere la quota gratuita di Groq (unica per tutta l'app).
 * Il giorno segue il fuso di Roma. I conteggi stanno nel {@link UsageStore}: nel database in esecuzione (resistono
 * ai riavvii e valgono con più istanze), in memoria nei test unitari.
 */
public class DailyQuota {

    private static final ZoneId ZONE = ZoneId.of("Europe/Rome");

    private final int limit;
    private final String feature;
    private final UsageStore store;

    /** In memoria (test unitari). */
    public DailyQuota(int limit) {
        this(limit, "default", UsageStore.inMemory());
    }

    public DailyQuota(int limit, String feature, UsageStore store) {
        this.limit = limit;
        this.feature = feature;
        this.store = store;
    }

    public int limit() {
        return limit;
    }

    /**
     * Conta una richiesta. Restituisce le richieste ancora disponibili oggi dopo questa.
     *
     * @throws LimitReachedException se oggi il limite è già stato raggiunto
     */
    public int reserve(UUID userId, Instant now) {
        LocalDate today = LocalDate.ofInstant(now, ZONE);
        int count = store.tryIncrement(userId, feature, today, limit);
        if (count < 0) {
            long secondsToMidnight = Duration.between(now, today.plusDays(1).atStartOfDay(ZONE).toInstant()).toSeconds();
            throw new LimitReachedException(Math.max(1, secondsToMidnight));
        }
        return Math.max(0, limit - count);
    }

    /** Restituisce una richiesta non andata a buon fine: un errore non consuma la quota. */
    public void release(UUID userId, Instant now) {
        store.decrement(userId, feature, LocalDate.ofInstant(now, ZONE));
    }

    public static class LimitReachedException extends RuntimeException {
        private final long retryAfterSeconds;

        public LimitReachedException(long retryAfterSeconds) {
            super("Daily limit reached");
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public long retryAfterSeconds() {
            return retryAfterSeconds;
        }
    }
}
