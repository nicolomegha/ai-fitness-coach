package com.aifitness.usage;

import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Contatori giornalieri in PostgreSQL: un solo comando atomico, corretto anche con richieste simultanee. */
@Component
public class JdbcUsageStore implements UsageStore {

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public JdbcUsageStore(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    public int tryIncrement(UUID userId, String feature, LocalDate day, int limit) {
        if (limit <= 0) return -1;
        // Inserisce 1 o incrementa, ma solo sotto il limite; senza riga restituita il limite era già raggiunto.
        List<Integer> result = jdbc.queryForList("""
            INSERT INTO daily_usage (user_id, feature, day, count) VALUES (?, ?, ?, 1)
            ON CONFLICT (user_id, feature, day)
            DO UPDATE SET count = daily_usage.count + 1 WHERE daily_usage.count < ?
            RETURNING count
            """, Integer.class, userId, feature, Date.valueOf(day), limit);
        return result.isEmpty() ? -1 : result.get(0);
    }

    @Override
    public void decrement(UUID userId, String feature, LocalDate day) {
        jdbc.update("UPDATE daily_usage SET count = GREATEST(count - 1, 0) WHERE user_id = ? AND feature = ? AND day = ?",
            userId, feature, Date.valueOf(day));
    }

    /** Ogni notte elimina i contatori più vecchi di una settimana. */
    @Scheduled(cron = "0 40 3 * * *", zone = "Europe/Rome")
    public void cleanup() {
        LocalDate before = LocalDate.now(clock.withZone(ZoneId.of("Europe/Rome"))).minusDays(7);
        jdbc.update("DELETE FROM daily_usage WHERE day < ?", Date.valueOf(before));
    }
}
