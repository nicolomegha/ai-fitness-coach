package com.aifitness.checkin;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WeeklyCheckInRepository extends JpaRepository<WeeklyCheckIn, UUID> {

    Optional<WeeklyCheckIn> findByUserIdAndWeekStart(UUID userId, LocalDate weekStart);

    Optional<WeeklyCheckIn> findFirstByUserIdAndWeekStartBeforeOrderByWeekStartDesc(UUID userId, LocalDate weekStart);

    List<WeeklyCheckIn> findTop12ByUserIdOrderByWeekStartDesc(UUID userId);

    /** Salva il check-in solo se la settimana non c'è già: due richieste insieme non creano doppioni né errori. */
    @Modifying
    @Query(value = "INSERT INTO weekly_checkins (id, user_id, week_start, content, created_at) VALUES (gen_random_uuid(), :userId, :week, :content, now()) "
        + "ON CONFLICT (user_id, week_start) DO NOTHING", nativeQuery = true)
    int insertIfAbsent(@Param("userId") UUID userId, @Param("week") LocalDate week, @Param("content") String content);
}
