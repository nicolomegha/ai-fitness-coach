package com.aifitness.training;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/** Un allenamento svolto, con le sue serie in ordine. */
@Entity
@Table(name = "workouts")
public class Workout {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "performed_on", nullable = false)
    private LocalDate performedOn;

    @Column(name = "title", nullable = false, length = 100)
    private String title;

    @Column(name = "duration_min")
    private Integer durationMin;

    @Column(name = "perceived_effort")
    private Integer perceivedEffort;

    @Column(name = "notes", length = 500)
    private String notes;

    @Column(name = "plan_id")
    private UUID planId;

    @Column(name = "plan_day")
    private Integer planDay;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @OneToMany(mappedBy = "workout", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    private List<WorkoutSet> sets = new ArrayList<>();

    protected Workout() {
        // Richiesto da JPA
    }

    public Workout(UUID userId, LocalDate performedOn, String title, Integer durationMin, Integer perceivedEffort,
                   String notes, UUID planId, Integer planDay) {
        this.userId = userId;
        this.performedOn = performedOn;
        this.title = title;
        this.durationMin = durationMin;
        this.perceivedEffort = perceivedEffort;
        this.notes = notes;
        this.planId = planId;
        this.planDay = planDay;
    }

    public void addSet(WorkoutSet set) {
        set.attachTo(this, sets.size());
        sets.add(set);
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public LocalDate getPerformedOn() { return performedOn; }
    public String getTitle() { return title; }
    public Integer getDurationMin() { return durationMin; }
    public Integer getPerceivedEffort() { return perceivedEffort; }
    public String getNotes() { return notes; }
    public UUID getPlanId() { return planId; }
    public Integer getPlanDay() { return planDay; }
    public Instant getCreatedAt() { return createdAt; }
    public List<WorkoutSet> getSets() { return sets; }
}
