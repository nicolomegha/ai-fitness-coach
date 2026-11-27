
package com.aifitness.fitness;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import com.aifitness.validation.AgeBetween;

public record FitnessProfileRequest(

    @NotNull
    @Min(50)
    @Max(250)
    Integer heightCm,

    @NotNull
    @DecimalMin("20.00")
    @DecimalMax("500.00")
    BigDecimal weightKg,

    // L'app è riservata ai maggiorenni: tratta dati sul corpo e dà consigli di allenamento.
    @NotNull
    @AgeBetween(min = 18, max = 120)
    LocalDate birthDate,

    @NotNull
    @Pattern(
        regexp = "WEIGHT_LOSS|MAINTENANCE|MUSCLE_GAIN"
    )
    String fitnessGoal,

    @NotNull
    @Pattern(
        regexp = "BEGINNER|INTERMEDIATE|ADVANCED"
    )
    String experienceLevel,

    @NotNull
    @Min(0)
    @Max(7)
    Integer trainingDaysPerWeek,

    // Sesso biologico: entra nella formula del metabolismo basale.
    @NotNull
    @Pattern(regexp = "MALE|FEMALE")
    String sex,

    // Attività quotidiana esclusi gli allenamenti (già contati da trainingDaysPerWeek).
    @NotNull
    @Pattern(regexp = "SEDENTARY|LIGHT|ACTIVE|VERY_ACTIVE")
    String activityLevel

) {}
