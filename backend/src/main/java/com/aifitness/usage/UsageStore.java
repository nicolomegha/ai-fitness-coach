package com.aifitness.usage;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Contatori giornalieri per utente e funzione (es. messaggi di chat). */
public interface UsageStore {

    /**
     * Aggiunge un utilizzo se non si è già al limite, in modo atomico.
     *
     * @return il nuovo conteggio, oppure {@code -1} se il limite era già raggiunto (nulla viene contato)
     */
    int tryIncrement(UUID userId, String feature, LocalDate day, int limit);

    /** Toglie un utilizzo (richiesta fallita: non consuma la quota). */
    void decrement(UUID userId, String feature, LocalDate day);

    /** In memoria, per i test unitari; si azzera al riavvio. */
    static UsageStore inMemory() {
        return new UsageStore() {
            private final Map<String, Integer> counts = new ConcurrentHashMap<>();

            private String key(UUID userId, String feature, LocalDate day) {
                return userId + "|" + feature + "|" + day;
            }

            @Override
            public int tryIncrement(UUID userId, String feature, LocalDate day, int limit) {
                int[] result = {-1};
                counts.compute(key(userId, feature, day), (k, v) -> {
                    int current = v == null ? 0 : v;
                    if (current >= limit) return current;
                    result[0] = current + 1;
                    return current + 1;
                });
                return result[0];
            }

            @Override
            public void decrement(UUID userId, String feature, LocalDate day) {
                counts.computeIfPresent(key(userId, feature, day), (k, v) -> Math.max(0, v - 1));
            }
        };
    }
}
