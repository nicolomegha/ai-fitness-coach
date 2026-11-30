package com.aifitness.nutrition;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Menu settimanale salvato come JSON ({@link MealPlanContent}); il più recente è quello attivo. */
@Entity
@Table(name = "meal_plans")
public class MealPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "source", nullable = false, length = 10)
    private String source;

    @Column(name = "model", nullable = false, length = 60)
    private String model;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    protected MealPlan() {
        // Richiesto da JPA
    }

    public MealPlan(UUID userId, Instant createdAt, String source, String model, String content) {
        this.userId = userId;
        this.createdAt = createdAt;
        this.source = source;
        this.model = model;
        this.content = content;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public Instant getCreatedAt() { return createdAt; }
    public String getSource() { return source; }
    public String getModel() { return model; }
    public String getContent() { return content; }

    public void setContent(String content) { this.content = content; }

}
