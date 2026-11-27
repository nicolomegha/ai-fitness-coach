package com.aifitness.measurements;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/** Una rilevazione corporea dell'utente. Almeno uno dei valori è presente (vincolo nel DB). */
@Entity
@Table(name = "body_measurements")
public class BodyMeasurement {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "measured_at", nullable = false)
    private Instant measuredAt;

    @Column(name = "weight_kg", precision = 6, scale = 2)
    private BigDecimal weightKg;

    @Column(name = "waist_cm", precision = 6, scale = 2)
    private BigDecimal waistCm;

    @Column(name = "hip_cm", precision = 6, scale = 2)
    private BigDecimal hipCm;

    @Column(name = "chest_cm", precision = 6, scale = 2)
    private BigDecimal chestCm;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected BodyMeasurement() {
        // Richiesto da JPA
    }

    public BodyMeasurement(
            UUID userId,
            Instant measuredAt,
            BigDecimal weightKg,
            BigDecimal waistCm,
            BigDecimal hipCm,
            BigDecimal chestCm
    ) {
        if (userId == null || measuredAt == null) {
            throw new IllegalArgumentException("User ID and measuredAt are required");
        }
        if (weightKg == null && waistCm == null && hipCm == null && chestCm == null) {
            throw new IllegalArgumentException("At least one measurement is required");
        }
        this.userId = userId;
        this.measuredAt = measuredAt;
        this.weightKg = weightKg;
        this.waistCm = waistCm;
        this.hipCm = hipCm;
        this.chestCm = chestCm;
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public Instant getMeasuredAt() { return measuredAt; }
    public BigDecimal getWeightKg() { return weightKg; }
    public BigDecimal getWaistCm() { return waistCm; }
    public BigDecimal getHipCm() { return hipCm; }
    public BigDecimal getChestCm() { return chestCm; }
    public Instant getCreatedAt() { return createdAt; }
}
