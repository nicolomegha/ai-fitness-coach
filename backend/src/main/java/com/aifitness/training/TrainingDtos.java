package com.aifitness.training;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Richieste e risposte dell'API allenamenti. */
public final class TrainingDtos {

    private TrainingDtos() {}

    /** Una serie. Forza: {@code reps} (+ {@code weightKg}); cardio: {@code durationSec} e/o {@code distanceKm}. */
    public record SetRequest(
        @Size(max = 60) String exerciseKey,
        @NotBlank @Size(max = 100) String exerciseName,
        @Min(1) @Max(1000) Integer reps,
        @DecimalMin("0") @DecimalMax("1000") @Digits(integer = 4, fraction = 1) BigDecimal weightKg,
        @Min(1) @Max(86400) Integer durationSec,
        @DecimalMin("0") @DecimalMax("1000") @Digits(integer = 4, fraction = 2) BigDecimal distanceKm
    ) {
        @AssertTrue(message = "a set needs reps, duration or distance")
        public boolean isMeasured() {
            return reps != null || durationSec != null || distanceKm != null;
        }
    }

    public record WorkoutRequest(
        @NotNull LocalDate performedOn,
        @NotBlank @Size(max = 100) String title,
        @Min(1) @Max(600) Integer durationMin,
        @Min(1) @Max(10) Integer perceivedEffort,
        @Size(max = 500) String notes,
        UUID planId,
        @Min(1) @Max(7) Integer planDay,
        @NotEmpty @Size(max = 200) List<@Valid @NotNull SetRequest> sets
    ) {}

    public record SetResponse(Integer reps, BigDecimal weightKg, Integer durationSec, BigDecimal distanceKm) {}

    /** Serie consecutive dello stesso esercizio. */
    public record ExerciseBlock(String exerciseKey, String exerciseName, List<SetResponse> sets) {}

    public record WorkoutResponse(
        UUID id,
        LocalDate performedOn,
        String title,
        Integer durationMin,
        Integer perceivedEffort,
        String notes,
        UUID planId,
        Integer planDay,
        Instant createdAt,
        List<ExerciseBlock> exercises,
        int totalSets,
        /** Somma di ripetizioni × carico delle serie con carico. */
        BigDecimal volumeKg
    ) {}

    public record WeekSummary(LocalDate weekStart, int sessions, int minutes, BigDecimal volumeKg) {}

    /**
     * @param targetPerWeek allenamenti a settimana previsti dal profilo; {@code null} senza profilo
     */
    public record SummaryResponse(List<WeekSummary> weeks, Integer targetPerWeek) {}

    public record UsedExercise(String id, String exerciseKey, String exerciseName, String type, LocalDate lastDate,
                               int sessions) {}

    /**
     * Valori di un esercizio in una data.
     *
     * @param estimatedOneRepMaxKg massimale stimato con la formula di Epley sulla serie migliore
     */
    public record ProgressPoint(LocalDate date, BigDecimal bestWeightKg, Integer bestReps, BigDecimal estimatedOneRepMaxKg,
                                BigDecimal volumeKg, int totalReps, Integer durationSec, BigDecimal distanceKm) {}

    public record ProgressResponse(String id, String exerciseName, String type, List<ProgressPoint> points) {}

    public record PlanResponse(UUID id, Instant createdAt, String source, String model, PlanContent content) {}

    /**
     * Piano attivo e settimana in corso (da lunedì, fuso di Roma).
     *
     * @param plan               {@code null} se non è mai stato generato
     * @param completedPlanDays  sessioni del piano già svolte questa settimana
     */
    public record PlanState(PlanResponse plan, LocalDate weekStart, LocalDate weekEnd, int sessionsThisWeek,
                            Integer targetPerWeek, List<Integer> completedPlanDays) {}
}
