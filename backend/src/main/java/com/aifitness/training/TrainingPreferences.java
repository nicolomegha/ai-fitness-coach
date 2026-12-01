package com.aifitness.training;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Preferenze di allenamento dell'utente (una riga per utente). */
@Entity
@Table(name = "training_preferences")
public class TrainingPreferences {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    /** JSON: elenco di {type, days}. */
    @Column(nullable = false)
    private String activities;

    @Column(name = "other_activity", length = 60)
    private String otherActivity;

    /** Attrezzatura separata da virgole. */
    @Column(nullable = false, length = 200)
    private String equipment;

    @Column(name = "session_minutes", nullable = false)
    private int sessionMinutes;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TrainingPreferences() {
    }

    public TrainingPreferences(UUID userId) {
        this.userId = userId;
    }

    public void update(String activities, String otherActivity, String equipment, int sessionMinutes, Instant now) {
        this.activities = activities;
        this.otherActivity = otherActivity;
        this.equipment = equipment;
        this.sessionMinutes = sessionMinutes;
        this.updatedAt = now;
    }

    public UUID getUserId() { return userId; }
    public String getActivities() { return activities; }
    public String getOtherActivity() { return otherActivity; }
    public String getEquipment() { return equipment; }
    public int getSessionMinutes() { return sessionMinutes; }
    public Instant getUpdatedAt() { return updatedAt; }
}
