package com.aifitness.auth;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Limite di tentativi a finestra scorrevole (es. login sbagliati per email e per indirizzo IP).
 * Con il database disponibile i tentativi si salvano nella tabella {@code auth_attempts}: resistono ai riavvii e
 * valgono con più istanze. Si salva solo l'hash della chiave, che contiene email o IP. Senza database (test dei
 * controller) restano in memoria.
 */
@Component
public class AttemptLimiter {

    /** Oltre questo numero di chiavi in memoria si eliminano quelle senza tentativi recenti. */
    private static final int CLEANUP_THRESHOLD = 10_000;

    private final Clock clock;
    private final JdbcTemplate jdbc;
    private final Map<String, Deque<Instant>> memory = new ConcurrentHashMap<>();

    /** Solo memoria (test unitari). */
    public AttemptLimiter(Clock clock) {
        this.clock = clock;
        this.jdbc = null;
    }

    @Autowired
    public AttemptLimiter(Clock clock, ObjectProvider<JdbcTemplate> jdbc) {
        this.clock = clock;
        this.jdbc = jdbc.getIfAvailable();
    }

    /** @return secondi da attendere se la chiave ha già raggiunto il limite nella finestra; vuoto se si può procedere */
    public OptionalLong blockedFor(String key, int limit, Duration window) {
        Instant now = clock.instant();
        Instant from = now.minus(window);
        Instant oldest;
        int count;
        if (jdbc != null) {
            var row = jdbc.queryForMap(
                "SELECT COUNT(*) AS n, MIN(attempted_at) AS oldest FROM auth_attempts WHERE key_hash = ? AND attempted_at > ?",
                Tokens.hash(key), Timestamp.from(from));
            count = ((Number) row.get("n")).intValue();
            oldest = row.get("oldest") == null ? null : ((Timestamp) row.get("oldest")).toInstant();
            if (count < limit) return OptionalLong.empty();
            // Con più tentativi del limite, si sblocca quando esce il tentativo che porta sotto il limite.
            if (count > limit) {
                oldest = jdbc.queryForObject(
                    "SELECT attempted_at FROM auth_attempts WHERE key_hash = ? AND attempted_at > ? "
                        + "ORDER BY attempted_at DESC OFFSET ? LIMIT 1",
                    Timestamp.class, Tokens.hash(key), Timestamp.from(from), limit - 1).toInstant();
            }
        } else {
            Deque<Instant> list = memory.get(key);
            if (list == null) return OptionalLong.empty();
            synchronized (list) {
                prune(list, from);
                if (list.size() < limit) return OptionalLong.empty();
                oldest = list.peekFirst();
            }
        }
        return OptionalLong.of(Math.max(1, Duration.between(now, oldest.plus(window)).toSeconds() + 1));
    }

    public void record(String key, Duration window) {
        Instant now = clock.instant();
        if (jdbc != null) {
            jdbc.update("INSERT INTO auth_attempts (key_hash, attempted_at) VALUES (?, ?)", Tokens.hash(key), Timestamp.from(now));
            return;
        }
        if (memory.size() > CLEANUP_THRESHOLD) cleanupMemory(now.minus(window));
        Deque<Instant> list = memory.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (list) {
            prune(list, now.minus(window));
            list.addLast(now);
        }
    }

    public void reset(String key) {
        if (jdbc != null) {
            jdbc.update("DELETE FROM auth_attempts WHERE key_hash = ?", Tokens.hash(key));
            return;
        }
        memory.remove(key);
    }

    /** Ogni ora elimina i tentativi più vecchi di un giorno (le finestre più lunghe durano un'ora). */
    @Scheduled(cron = "0 15 * * * *")
    public void cleanup() {
        if (jdbc != null) {
            jdbc.update("DELETE FROM auth_attempts WHERE attempted_at < ?", Timestamp.from(clock.instant().minus(Duration.ofDays(1))));
        }
    }

    private static void prune(Deque<Instant> list, Instant from) {
        while (!list.isEmpty() && !list.peekFirst().isAfter(from)) list.pollFirst();
    }

    private void cleanupMemory(Instant from) {
        memory.entrySet().removeIf(e -> {
            synchronized (e.getValue()) {
                prune(e.getValue(), from);
                return e.getValue().isEmpty();
            }
        });
    }

    /** Troppi tentativi: riprovare dopo {@code retryAfterSeconds}. */
    public static class TooManyAttemptsException extends RuntimeException {
        private final long retryAfterSeconds;

        public TooManyAttemptsException(long retryAfterSeconds) {
            super("Too many attempts");
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public long retryAfterSeconds() {
            return retryAfterSeconds;
        }
    }
}
