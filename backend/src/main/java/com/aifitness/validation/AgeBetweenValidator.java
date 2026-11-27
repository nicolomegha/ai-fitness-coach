package com.aifitness.validation;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class AgeBetweenValidator implements ConstraintValidator<AgeBetween, LocalDate> {

    private final Clock clock;
    private int min;
    private int max;

    public AgeBetweenValidator() {
        this(Clock.systemDefaultZone());
    }

    /** Per i test: permette di fissare la data odierna. */
    AgeBetweenValidator(Clock clock) {
        this.clock = clock;
    }

    @Override
    public void initialize(AgeBetween annotation) {
        this.min = annotation.min();
        this.max = annotation.max();
    }

    @Override
    public boolean isValid(LocalDate birthDate, ConstraintValidatorContext context) {
        if (birthDate == null) {
            return true;
        }
        LocalDate today = LocalDate.now(clock);
        if (birthDate.isAfter(today)) {
            return false;
        }
        int age = Period.between(birthDate, today).getYears();
        return age >= min && age <= max;
    }
}
