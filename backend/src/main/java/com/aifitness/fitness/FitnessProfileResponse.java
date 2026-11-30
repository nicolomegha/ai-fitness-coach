
package com.aifitness.fitness;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record FitnessProfileResponse(

    UUID id,

    Integer heightCm,

    BigDecimal weightKg,

    LocalDate birthDate,

    String fitnessGoal,

    String experienceLevel,

    Integer trainingDaysPerWeek,

    /** null per i profili creati prima che il campo esistesse. */
    String sex,

    /** null per i profili creati prima che il campo esistesse. */
    String activityLevel,

    Instant createdAt,

    Instant updatedAt,

    String dietType,

    List<String> excludedFoods,

    Integer mealsPerDay

) {

    /** Senza preferenze alimentari (valori predefiniti). */
    public FitnessProfileResponse(UUID id, Integer heightCm, BigDecimal weightKg, LocalDate birthDate, String fitnessGoal,
                                  String experienceLevel, Integer trainingDaysPerWeek, String sex, String activityLevel,
                                  Instant createdAt, Instant updatedAt) {
        this(id, heightCm, weightKg, birthDate, fitnessGoal, experienceLevel, trainingDaysPerWeek, sex, activityLevel,
            createdAt, updatedAt, "OMNIVORE", List.of(), 4);
    }

    public static FitnessProfileResponse from(
            FitnessProfile profile
    ) {

        return new FitnessProfileResponse(
            profile.getId(),
            profile.getHeightCm(),
            profile.getWeightKg(),
            profile.getBirthDate(),
            profile.getFitnessGoal(),
            profile.getExperienceLevel(),
            profile.getTrainingDaysPerWeek(),
            profile.getSex(),
            profile.getActivityLevel(),
            profile.getCreatedAt(),
            profile.getUpdatedAt(),
            profile.getDietType(),
            profile.getExcludedFoods(),
            profile.getMealsPerDay()
        );
    }
}
