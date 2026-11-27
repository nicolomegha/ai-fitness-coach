package com.aifitness.measurements;

import java.math.BigDecimal;
import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnore;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;

/**
 * Nuova misurazione. Ogni valore è facoltativo ma ne serve almeno uno.
 * {@code measuredAt} facoltativo: se assente si usa l'istante corrente; non può essere nel futuro.
 */
public record MeasurementRequest(

    Instant measuredAt,

    // Stessi limiti del peso nel profilo fitness.
    @DecimalMin("20.00") @DecimalMax("500.00") @Digits(integer = 3, fraction = 2)
    BigDecimal weightKg,

    @DecimalMin("30.00") @DecimalMax("300.00") @Digits(integer = 3, fraction = 2)
    BigDecimal waistCm,

    @DecimalMin("30.00") @DecimalMax("300.00") @Digits(integer = 3, fraction = 2)
    BigDecimal hipCm,

    @DecimalMin("30.00") @DecimalMax("300.00") @Digits(integer = 3, fraction = 2)
    BigDecimal chestCm

) {

    @JsonIgnore
    @AssertTrue(message = "at least one measurement is required")
    public boolean isAnyValuePresent() {
        return weightKg != null || waistCm != null || hipCm != null || chestCm != null;
    }
}
