
package com.aifitness.fitness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import jakarta.validation.constraints.Size;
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
    String activityLevel,

    // Preferenze alimentari: facoltative (se mancano restano quelle salvate o i valori predefiniti).
    @Pattern(regexp = "OMNIVORE|PESCATARIAN|VEGETARIAN|VEGAN")
    String dietType,

    @Size(max = 7)
    List<@NotNull @Pattern(regexp = "LACTOSE|GLUTEN|NUTS|EGGS|FISH|SHELLFISH|SOY") String> excludedFoods,

    @Min(3)
    @Max(5)
    Integer mealsPerDay

) {

    /** Senza preferenze alimentari. */
    public FitnessProfileRequest(Integer heightCm, BigDecimal weightKg, LocalDate birthDate, String fitnessGoal,
                                 String experienceLevel, Integer trainingDaysPerWeek, String sex, String activityLevel) {
        this(heightCm, weightKg, birthDate, fitnessGoal, experienceLevel, trainingDaysPerWeek, sex, activityLevel,
            null, null, null);
    }
}
