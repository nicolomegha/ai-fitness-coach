package com.aifitness.nutrition;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Alimento da aggiungere al diario. I valori sono quelli della porzione mangiata (già calcolati
 * dal client dai valori per 100 g, oppure stimati dall'AI o scritti a mano).
 * Che la data non sia nel futuro lo verifica il service (dipende dal giorno corrente).
 */
public record FoodEntryRequest(

    @NotNull
    LocalDate eatenOn,

    @NotNull
    @Pattern(regexp = "BREAKFAST|LUNCH|DINNER|SNACK")
    String meal,

    @NotBlank
    @Size(max = 200)
    String name,

    @Size(max = 120)
    String brand,

    @DecimalMin("0.1") @DecimalMax("5000") @Digits(integer = 4, fraction = 1)
    BigDecimal grams,

    @NotNull @DecimalMin("0") @DecimalMax("10000") @Digits(integer = 5, fraction = 1)
    BigDecimal kcal,

    @NotNull @DecimalMin("0") @DecimalMax("1000") @Digits(integer = 4, fraction = 1)
    BigDecimal proteinG,

    @NotNull @DecimalMin("0") @DecimalMax("1000") @Digits(integer = 4, fraction = 1)
    BigDecimal carbsG,

    @NotNull @DecimalMin("0") @DecimalMax("1000") @Digits(integer = 4, fraction = 1)
    BigDecimal fatG,

    @DecimalMin("0") @DecimalMax("1000") @Digits(integer = 4, fraction = 1)
    BigDecimal fiberG,

    @NotNull
    @Pattern(regexp = "BASE|OFF|AI|MANUAL")
    String source,

    @Size(max = 64)
    String sourceRef

) {}
