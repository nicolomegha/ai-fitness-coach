package com.aifitness.notifications;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReminderSettingsRepository extends JpaRepository<ReminderSettings, UUID> {

    @Query("select r from ReminderSettings r where r.diaryEnabled = true or r.workoutEnabled = true or r.weighEnabled = true or r.checkinEnabled = true")
    List<ReminderSettings> findActive();

    // Segna il promemoria come inviato oggi solo se non lo era già: con più istanze del backend parte una volta sola.

    @Modifying
    @Query("update ReminderSettings r set r.lastDiary = :day where r.userId = :id and (r.lastDiary is null or r.lastDiary < :day)")
    int claimDiary(@Param("id") UUID userId, @Param("day") LocalDate day);

    @Modifying
    @Query("update ReminderSettings r set r.lastWorkout = :day where r.userId = :id and (r.lastWorkout is null or r.lastWorkout < :day)")
    int claimWorkout(@Param("id") UUID userId, @Param("day") LocalDate day);

    @Modifying
    @Query("update ReminderSettings r set r.lastCheckin = :day where r.userId = :id and (r.lastCheckin is null or r.lastCheckin < :day)")
    int claimCheckin(@Param("id") UUID userId, @Param("day") LocalDate day);

    @Modifying
    @Query("update ReminderSettings r set r.lastWeigh = :day where r.userId = :id and (r.lastWeigh is null or r.lastWeigh < :day)")
    int claimWeigh(@Param("id") UUID userId, @Param("day") LocalDate day);
}
