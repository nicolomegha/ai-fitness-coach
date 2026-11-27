package com.aifitness.training;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class TrainingCalculationsTest {

    private static WorkoutSet strength(String key, String name, int reps, String kg) {
        return new WorkoutSet(key, name, reps, new BigDecimal(kg), null, null);
    }

    @Test
    void epleyEstimatesOneRepMax() {
        assertEquals(new BigDecimal("80.0"), TrainingService.epley(new BigDecimal("80"), 1));
        assertEquals(new BigDecimal("106.7"), TrainingService.epley(new BigDecimal("80"), 10)); // 80 × (1 + 10/30)
    }

    @Test
    void progressPointPicksTheBestSetAndSumsVolume() {
        var point = TrainingService.point(LocalDate.of(2026, 11, 20), List.of(
            strength("squat", "Squat", 8, "60"),
            strength("squat", "Squat", 6, "70"),
            strength("squat", "Squat", 15, "50")));

        assertEquals(new BigDecimal("70"), point.bestWeightKg());
        assertEquals(6, point.bestReps());
        // 1RM migliore fra le serie fino a 12 ripetizioni: 70 × 1,2 = 84 (la serie da 15 non conta).
        assertEquals(new BigDecimal("84.0"), point.estimatedOneRepMaxKg());
        assertEquals(new BigDecimal("1650.0"), point.volumeKg()); // 480 + 420 + 750
        assertEquals(29, point.totalReps());
        assertNull(point.durationSec());
    }

    @Test
    void cardioPointSumsTimeAndDistance() {
        var point = TrainingService.point(LocalDate.of(2026, 11, 20), List.of(
            new WorkoutSet("running", "Corsa", null, null, 1500, new BigDecimal("5.00")),
            new WorkoutSet("running", "Corsa", null, null, 600, new BigDecimal("2.25"))));

        assertEquals(2100, point.durationSec());
        assertEquals(new BigDecimal("7.25"), point.distanceKm());
        assertNull(point.bestWeightKg());
        assertEquals(new BigDecimal("0.0"), point.volumeKg());
    }

    @Test
    void responseGroupsConsecutiveSetsOfTheSameExercise() {
        Workout w = new Workout(UUID.randomUUID(), LocalDate.of(2026, 11, 20), "Gambe", 60, 7, null, null, null);
        w.addSet(strength("squat", "Squat con bilanciere", 8, "60"));
        w.addSet(strength("squat", "Squat con bilanciere", 8, "60"));
        w.addSet(new WorkoutSet(null, "Saltelli", 20, null, null, null));
        w.addSet(new WorkoutSet(null, "saltelli ", 20, null, null, null));

        var res = TrainingService.toResponse(w);

        assertEquals(2, res.exercises().size());
        assertEquals(2, res.exercises().get(0).sets().size());
        assertEquals(2, res.exercises().get(1).sets().size()); // stesso nome personalizzato, maiuscole a parte
        assertEquals(4, res.totalSets());
        assertEquals(new BigDecimal("960.0"), res.volumeKg());
    }

    @Test
    void weeksStartOnMonday() {
        assertEquals(LocalDate.of(2026, 11, 23), TrainingService.weekStart(LocalDate.of(2026, 11, 29))); // domenica
        assertEquals(LocalDate.of(2026, 11, 23), TrainingService.weekStart(LocalDate.of(2026, 11, 23)));
    }
}
