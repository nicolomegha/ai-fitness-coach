
package com.aifitness.fitness;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;

public record FitnessProfileRequest(

    @NotNull
    @Min(50)
    @Max(250)
    Integer heightCm,

    @NotNull
    @DecimalMin("20.00")
    @DecimalMax("500.00")
    BigDecimal weightKg,

    @NotNull
    @Past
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
    Integer trainingDaysPerWeek

) {}
