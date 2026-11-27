package com.aifitness.validation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.annotation.Annotation;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;

import jakarta.validation.Payload;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AgeBetweenValidatorTest {

    // "Oggi" fissato al 27/11/2026 per test deterministici.
    private static final Clock TODAY = Clock.fixed(
        LocalDate.of(2026, 11, 27).atStartOfDay(ZoneOffset.UTC).toInstant(),
        ZoneOffset.UTC
    );

    private AgeBetweenValidator validator;

    @BeforeEach
    void setUp() {
        validator = new AgeBetweenValidator(TODAY);
        validator.initialize(ageBetween(18, 120));
    }

    @Test
    void acceptsEighteenthBirthdayToday() {
        assertTrue(validator.isValid(LocalDate.of(2008, 11, 27), null));
    }

    @Test
    void rejectsOneDayBeforeEighteenthBirthday() {
        assertFalse(validator.isValid(LocalDate.of(2008, 11, 28), null));
    }

    @Test
    void acceptsTypicalAdult() {
        assertTrue(validator.isValid(LocalDate.of(1995, 5, 10), null));
    }

    @Test
    void acceptsMaximumAge() {
        assertTrue(validator.isValid(LocalDate.of(1906, 1, 1), null));
    }

    @Test
    void rejectsAboveMaximumAge() {
        assertFalse(validator.isValid(LocalDate.of(1905, 11, 27), null));
    }

    @Test
    void rejectsFutureDate() {
        assertFalse(validator.isValid(LocalDate.of(2027, 1, 1), null));
    }

    @Test
    void treatsNullAsValidSoNotNullHandlesIt() {
        assertTrue(validator.isValid(null, null));
    }

    private static AgeBetween ageBetween(int min, int max) {
        return new AgeBetween() {
            @Override public int min() { return min; }
            @Override public int max() { return max; }
            @Override public String message() { return ""; }
            @Override public Class<?>[] groups() { return new Class<?>[0]; }
            @SuppressWarnings("unchecked")
            @Override public Class<? extends Payload>[] payload() { return new Class[0]; }
            @Override public Class<? extends Annotation> annotationType() { return AgeBetween.class; }
        };
    }
}
