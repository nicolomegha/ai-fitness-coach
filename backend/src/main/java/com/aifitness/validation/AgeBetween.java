package com.aifitness.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * La data di nascita annotata deve corrispondere a un'età compresa tra {@code min} e {@code max}
 * anni compiuti, calcolata rispetto alla data odierna. Un valore {@code null} è considerato valido:
 * combinare con {@code @NotNull} se il campo è obbligatorio.
 */
@Documented
@Constraint(validatedBy = AgeBetweenValidator.class)
@Target({ ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT })
@Retention(RetentionPolicy.RUNTIME)
public @interface AgeBetween {

    int min();

    int max();

    String message() default "age must be between {min} and {max}";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
