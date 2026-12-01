package com.aifitness.notifications;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Promemoria scelti dall'utente (una riga per utente). */
@Entity
@Table(name = "reminder_settings")
public class ReminderSettings {

    @Id
    @Column(name = "user_id")
    UUID userId;

    @Column(nullable = false, length = 50)
    String timezone;

    @Column(name = "diary_enabled", nullable = false)
    boolean diaryEnabled;

    @Column(name = "diary_time", nullable = false)
    LocalTime diaryTime;

    @Column(name = "workout_enabled", nullable = false)
    boolean workoutEnabled;

    /** Giorni ISO separati da virgole (1 = lunedì). */
    @Column(name = "workout_days", nullable = false, length = 20)
    String workoutDays;

    @Column(name = "workout_time", nullable = false)
    LocalTime workoutTime;

    @Column(name = "weigh_enabled", nullable = false)
    boolean weighEnabled;

    @Column(name = "weigh_day", nullable = false)
    int weighDay;

    @Column(name = "weigh_time", nullable = false)
    LocalTime weighTime;

    /** Promemoria del check-in settimanale: lunedì alle 9. */
    @Column(name = "checkin_enabled", nullable = false)
    boolean checkinEnabled;

    @Column(name = "last_checkin")
    java.time.LocalDate lastCheckin;

    @Column(name = "last_diary")
    LocalDate lastDiary;

    @Column(name = "last_workout")
    LocalDate lastWorkout;

    @Column(name = "last_weigh")
    LocalDate lastWeigh;

    @Column(name = "updated_at", nullable = false)
    Instant updatedAt;

    protected ReminderSettings() {
    }

    ReminderSettings(UUID userId) {
        this.userId = userId;
    }
}
