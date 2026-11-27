package com.aifitness.training;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Una serie: ripetizioni e carico, oppure tempo e/o distanza. */
@Entity
@Table(name = "workout_sets")
public class WorkoutSet {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "workout_id", nullable = false)
    private Workout workout;

    @Column(name = "position", nullable = false)
    private int position;

    @Column(name = "exercise_key", length = 60)
    private String exerciseKey;

    @Column(name = "exercise_name", nullable = false, length = 100)
    private String exerciseName;

    @Column(name = "reps")
    private Integer reps;

    @Column(name = "weight_kg", precision = 5, scale = 1)
    private BigDecimal weightKg;

    @Column(name = "duration_sec")
    private Integer durationSec;

    @Column(name = "distance_km", precision = 5, scale = 2)
    private BigDecimal distanceKm;

    protected WorkoutSet() {
        // Richiesto da JPA
    }

    public WorkoutSet(String exerciseKey, String exerciseName, Integer reps, BigDecimal weightKg, Integer durationSec,
                      BigDecimal distanceKm) {
        this.exerciseKey = exerciseKey;
        this.exerciseName = exerciseName;
        this.reps = reps;
        this.weightKg = weightKg;
        this.durationSec = durationSec;
        this.distanceKm = distanceKm;
    }

    void attachTo(Workout workout, int position) {
        this.workout = workout;
        this.position = position;
    }

    /** Chiave per raggruppare le serie dello stesso esercizio: catalogo, oppure nome scritto dall'utente. */
    public String exerciseId() {
        return exerciseKey != null ? exerciseKey : "custom:" + exerciseName.trim().toLowerCase();
    }

    public Workout getWorkout() { return workout; }
    public int getPosition() { return position; }
    public String getExerciseKey() { return exerciseKey; }
    public String getExerciseName() { return exerciseName; }
    public Integer getReps() { return reps; }
    public BigDecimal getWeightKg() { return weightKg; }
    public Integer getDurationSec() { return durationSec; }
    public BigDecimal getDistanceKm() { return distanceKm; }
}
