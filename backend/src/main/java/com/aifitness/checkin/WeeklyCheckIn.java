package com.aifitness.checkin;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Check-in di una settimana (contenuto JSON calcolato una volta). */
@Entity
@Table(name = "weekly_checkins")
public class WeeklyCheckIn {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    UUID id;

    @Column(name = "user_id", nullable = false)
    UUID userId;

    @Column(name = "week_start", nullable = false)
    LocalDate weekStart;

    @Column(nullable = false)
    String content;

    @Column(name = "created_at", nullable = false)
    Instant createdAt;

    @Column(name = "seen_at")
    Instant seenAt;

    protected WeeklyCheckIn() {
    }

    WeeklyCheckIn(UUID userId, LocalDate weekStart, String content, Instant createdAt) {
        this.userId = userId;
        this.weekStart = weekStart;
        this.content = content;
        this.createdAt = createdAt;
    }
}
