package com.aifitness.nutrition;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/** Un alimento mangiato: valori della porzione, non per 100 g. */
@Entity
@Table(name = "food_entries")
public class FoodEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "eaten_on", nullable = false)
    private LocalDate eatenOn;

    @Column(name = "meal", nullable = false, length = 20)
    private String meal;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "brand", length = 120)
    private String brand;

    @Column(name = "grams", precision = 6, scale = 1)
    private BigDecimal grams;

    @Column(name = "kcal", nullable = false, precision = 6, scale = 1)
    private BigDecimal kcal;

    @Column(name = "protein_g", nullable = false, precision = 6, scale = 1)
    private BigDecimal proteinG;

    @Column(name = "carbs_g", nullable = false, precision = 6, scale = 1)
    private BigDecimal carbsG;

    @Column(name = "fat_g", nullable = false, precision = 6, scale = 1)
    private BigDecimal fatG;

    @Column(name = "fiber_g", precision = 6, scale = 1)
    private BigDecimal fiberG;

    @Column(name = "source", nullable = false, length = 10)
    private String source;

    @Column(name = "source_ref", length = 64)
    private String sourceRef;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected FoodEntry() {
        // Richiesto da JPA
    }

    public FoodEntry(UUID userId, FoodEntryRequest r) {
        this.userId = userId;
        this.eatenOn = r.eatenOn();
        this.meal = r.meal();
        this.name = r.name().trim();
        this.brand = r.brand() == null || r.brand().isBlank() ? null : r.brand().trim();
        this.grams = r.grams();
        this.kcal = r.kcal();
        this.proteinG = r.proteinG();
        this.carbsG = r.carbsG();
        this.fatG = r.fatG();
        this.fiberG = r.fiberG();
        this.source = r.source();
        this.sourceRef = r.sourceRef() == null || r.sourceRef().isBlank() ? null : r.sourceRef().trim();
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public LocalDate getEatenOn() { return eatenOn; }
    public String getMeal() { return meal; }
    public String getName() { return name; }
    public String getBrand() { return brand; }
    public BigDecimal getGrams() { return grams; }
    public BigDecimal getKcal() { return kcal; }
    public BigDecimal getProteinG() { return proteinG; }
    public BigDecimal getCarbsG() { return carbsG; }
    public BigDecimal getFatG() { return fatG; }
    public BigDecimal getFiberG() { return fiberG; }
    public String getSource() { return source; }
    public String getSourceRef() { return sourceRef; }
    public Instant getCreatedAt() { return createdAt; }
}
