package com.aifitness.targets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;

/** Valori attesi calcolati a mano con le stesse formule (vedi commenti). */
class TargetCalculatorTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 1);

    private static TargetCalculator.Targets calc(String sex, String birth, int height, String weight,
                                                 String activity, int days, String goal) {
        return TargetCalculator.calculate(new TargetCalculator.Input(
            sex, LocalDate.parse(birth), height, new BigDecimal(weight), activity, days, goal), TODAY);
    }

    @Test
    void weightLossForSedentaryManTrainingThreeTimes() {
        // BMR = 10*80 + 6,25*180 - 5*30 + 5 = 1780; fattore 1,20 + 3*0,05 = 1,35; TDEE = 2403
        // deficit 20% = 481 -> 1922 -> 1920 kcal
        var t = calc("MALE", "1996-01-01", 180, "80", "SEDENTARY", 3, "WEIGHT_LOSS");

        assertEquals(30, t.age());
        assertEquals(1780, t.bmrKcal());
        assertEquals(0, t.activityFactor().compareTo(new BigDecimal("1.35")));
        assertEquals(2400, t.tdeeKcal());
        assertEquals(1920, t.calories());
        assertEquals(-480, t.adjustmentKcal());
        assertEquals(160, t.proteinG());     // 2,0 g/kg * 80
        assertEquals(53, t.fatG());          // 25% di 1920 / 9
        assertEquals(201, t.carbsG());       // (1920 - 640 - 477) / 4
        assertEquals(27, t.fiberG());        // 14 g ogni 1000 kcal
        assertEquals(2800, t.waterMl());     // 35 ml/kg
        assertEquals(3, t.trainingSessionsPerWeek());
        assertEquals(0, t.bmi().compareTo(new BigDecimal("24.7")));
        assertEquals(0, t.expectedWeeklyChangeKg().compareTo(new BigDecimal("-0.44")));
        assertTrue(t.notes().isEmpty());
    }

    @Test
    void maintenanceForActiveWoman() {
        // BMR = 600 + 1031,25 - 200 - 161 = 1270,25; fattore 1,45; TDEE = 1842 -> 1840
        var t = calc("FEMALE", "1986-01-01", 165, "60", "ACTIVE", 0, "MAINTENANCE");

        assertEquals(1270, t.bmrKcal());
        assertEquals(1840, t.calories());
        assertEquals(0, t.adjustmentKcal());
        assertEquals(96, t.proteinG());      // 1,6 g/kg * 60
        assertEquals(51, t.fatG());
        assertEquals(249, t.carbsG());
        assertEquals(0, t.expectedWeeklyChangeKg().compareTo(BigDecimal.ZERO.setScale(2)));
    }

    @Test
    void macrosAddUpToCalories() {
        var t = calc("FEMALE", "1986-01-01", 165, "60", "ACTIVE", 4, "MUSCLE_GAIN");
        int fromMacros = t.proteinG() * 4 + t.carbsG() * 4 + t.fatG() * 9;
        assertTrue(Math.abs(fromMacros - t.calories()) <= 10, "macro " + fromMacros + " vs " + t.calories());
    }

    @Test
    void caloriesNeverGoBelowSafetyFloor() {
        // TDEE ~1209, con il 20% di deficit sarebbero ~967 kcal
        var t = calc("FEMALE", "1966-01-01", 155, "50", "SEDENTARY", 0, "WEIGHT_LOSS");

        assertEquals(1200, t.calories());
        assertTrue(t.notes().stream().anyMatch(n -> n.contains("soglia minima")));
    }

    @Test
    void underweightUsersGetMaintenanceInsteadOfDeficit() {
        var t = calc("MALE", "2001-01-01", 180, "58", "LIGHT", 3, "WEIGHT_LOSS");

        assertEquals(0, t.adjustmentKcal());
        assertEquals(t.tdeeKcal(), t.calories());
        assertTrue(t.notes().stream().anyMatch(n -> n.contains("BMI")));
    }

    @Test
    void deficitIsCappedForHighExpenditure() {
        var t = calc("MALE", "1996-01-01", 195, "110", "VERY_ACTIVE", 6, "WEIGHT_LOSS");
        assertEquals(-750, t.adjustmentKcal(), 10);
    }

    @Test
    void surplusIsCappedForLeanBulk() {
        // TDEE = 2017,5 * 1,9 = 3833 -> +10% sarebbe 383, limitato a 300
        var t = calc("MALE", "2001-01-01", 190, "95", "VERY_ACTIVE", 6, "MUSCLE_GAIN");

        assertEquals(3830, t.tdeeKcal());
        assertEquals(4130, t.calories());
        assertEquals(300, t.adjustmentKcal());
        assertTrue(t.expectedWeeklyChangeKg().signum() > 0);
    }

    @Test
    void proteinUsesReferenceWeightForHighBmi() {
        // Peso di riferimento = 27 * 1,75^2 = 82,7 kg -> 2,0 g/kg = 165 g (non 240 g)
        var t = calc("MALE", "1991-01-01", 175, "120", "SEDENTARY", 2, "WEIGHT_LOSS");

        assertEquals(165, t.proteinG());
        assertTrue(t.notes().stream().anyMatch(n -> n.contains("peso di riferimento di 83 kg")));
    }

    // Uomo 30 anni, 180 cm, 80 kg, sedentario, 3 allenamenti: formula 2.403 kcal (vedi primo test).
    private static TargetCalculator.Targets withObserved(double observedTdee) {
        return TargetCalculator.calculate(new TargetCalculator.Input("MALE", LocalDate.parse("1996-01-01"), 180,
            new BigDecimal("80"), "SEDENTARY", 3, "WEIGHT_LOSS"), TODAY,
            new EnergyBalance.Observed(observedTdee, 14, 2300, -0.3));
    }

    @Test
    void withoutObservedDataTheFormulaIsUsed() {
        var t = calc("MALE", "1996-01-01", 180, "80", "SEDENTARY", 3, "WEIGHT_LOSS");
        assertEquals("FORMULA", t.tdeeSource());
        assertEquals(2400, t.formulaTdeeKcal());
        assertEquals(null, t.observedTdeeKcal());
    }

    @Test
    void observedTdeeReplacesTheFormula() {
        var t = withObserved(2650);

        assertEquals("OBSERVED", t.tdeeSource());
        assertEquals(2650, t.tdeeKcal());
        assertEquals(2400, t.formulaTdeeKcal());
        assertEquals(2650, t.observedTdeeKcal());
        assertEquals(14, t.observedDays());
        assertEquals(2120, t.calories()); // 2.650 - 20% = 2.120
        assertTrue(t.notes().isEmpty());
    }

    @Test
    void observedTdeeIsCappedAtTwentyPercentFromTheFormula() {
        var low = withObserved(1800); // sotto l'80% di 2.403 = 1.922

        assertEquals(1920, low.tdeeKcal());
        assertEquals(1800, low.observedTdeeKcal());
        assertTrue(low.notes().stream().anyMatch(n -> n.contains("registrare tutti i pasti")));
        assertEquals(2880, withObserved(3500).tdeeKcal()); // 2.403 × 1,2 = 2.884
    }

    @Test
    void implausibleObservedTdeeIsIgnored() {
        var t = withObserved(900); // sotto il metabolismo basale (1.780): diario chiaramente incompleto
        assertEquals("FORMULA", t.tdeeSource());
        assertEquals(2400, t.tdeeKcal());
    }
}
