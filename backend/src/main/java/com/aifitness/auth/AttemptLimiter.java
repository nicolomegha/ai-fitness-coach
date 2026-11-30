package com.aifitness.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * Limite di tentativi a finestra scorrevole (es. login sbagliati per email e per indirizzo IP), in memoria.
 * Basta per un solo server; con più istanze andrà spostato in un archivio condiviso.
 */
@Component
public class AttemptLimiter {

    /** Oltre questo numero di chiavi si eliminano quelle senza tentativi recenti. */
    private static final int CLEANUP_THRESHOLD = 10_000;

    private final Clock clock;
    private final Map<String, Deque<Instant>> attempts = new ConcurrentHashMap<>();

    public AttemptLimiter(Clock clock) {
        this.clock = clock;
    }

    /** @return secondi da attendere se la chiave ha già raggiunto il limite nella finestra; vuoto se si può procedere */
    public OptionalLong blockedFor(String key, int limit, Duration window) {
        Instant now = clock.instant();
        Deque<Instant> list = attempts.get(key);
        if (list == null) return OptionalLong.empty();
        synchronized (list) {
            prune(list, now.minus(window));
            if (list.size() < limit) return OptionalLong.empty();
            Instant oldest = list.peekFirst();
            return OptionalLong.of(Math.max(1, Duration.between(now, oldest.plus(window)).toSeconds() + 1));
        }
    }

    public void record(String key, Duration window) {
        Instant now = clock.instant();
        if (attempts.size() > CLEANUP_THRESHOLD) cleanup(now.minus(window));
        Deque<Instant> list = attempts.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (list) {
            prune(list, now.minus(window));
            list.addLast(now);
        }
    }

    public void reset(String key) {
        attempts.remove(key);
    }

    private static void prune(Deque<Instant> list, Instant from) {
        while (!list.isEmpty() && list.peekFirst().isBefore(from)) list.pollFirst();
    }

    private void cleanup(Instant from) {
        attempts.entrySet().removeIf(e -> {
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
