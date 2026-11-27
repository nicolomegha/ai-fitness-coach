package com.aifitness.chat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limite giornaliero di richieste per utente, per proteggere la quota gratuita di Groq (unica per
 * tutta l'app). Il giorno segue il fuso di Roma. In memoria: si azzera al riavvio del server.
 */
public class DailyQuota {

    private static final ZoneId ZONE = ZoneId.of("Europe/Rome");

    private final int limit;
    private final Map<UUID, Count> usage = new ConcurrentHashMap<>();

    private record Count(LocalDate day, int value) {}

    public DailyQuota(int limit) {
        this.limit = limit;
    }

    /**
     * Conta una richiesta. Restituisce le richieste ancora disponibili oggi dopo questa.
     *
     * @throws LimitReachedException se oggi il limite è già stato raggiunto
     */
    public int reserve(UUID userId, Instant now) {
        LocalDate today = LocalDate.ofInstant(now, ZONE);
        Count updated = usage.compute(userId, (id, current) -> {
            int value = current == null || !current.day().equals(today) ? 0 : current.value();
            return new Count(today, value + 1);
        });
        if (updated.value() > limit) {
            release(userId, now);
            long secondsToMidnight = Duration.between(now, today.plusDays(1).atStartOfDay(ZONE).toInstant()).toSeconds();
            throw new LimitReachedException(Math.max(1, secondsToMidnight));
        }
        return Math.max(0, limit - updated.value());
    }

    /** Restituisce una richiesta non andata a buon fine: un errore non consuma la quota. */
    public void release(UUID userId, Instant now) {
        LocalDate today = LocalDate.ofInstant(now, ZONE);
        usage.computeIfPresent(userId, (id, current) ->
            current.day().equals(today) ? new Count(today, Math.max(0, current.value() - 1)) : current);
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
