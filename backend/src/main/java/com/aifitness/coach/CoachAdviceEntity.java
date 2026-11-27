package com.aifitness.coach;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "coach_advice")
public class CoachAdviceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "model", nullable = false, length = 64)
    private String model;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    protected CoachAdviceEntity() {
        // Richiesto da JPA
    }

    public CoachAdviceEntity(UUID userId, Instant createdAt, String model, String content) {
        this.userId = userId;
        this.createdAt = createdAt;
        this.model = model;
        this.content = content;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public Instant getCreatedAt() { return createdAt; }
    public String getModel() { return model; }
    public String getContent() { return content; }
}
