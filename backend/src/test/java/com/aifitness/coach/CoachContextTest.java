package com.aifitness.coach;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.aifitness.training.Workout;
import com.aifitness.training.WorkoutSet;

class CoachContextTest {

    private static Workout workout(LocalDate date, WorkoutSet... sets) {
        Workout w = new Workout(UUID.randomUUID(), date, "Allenamento", null, null, null, null, null);
        for (WorkoutSet s : sets) w.addSet(s);
        return w;
    }

    private static WorkoutSet set(String key, String name, int reps, String kg) {
        return new WorkoutSet(key, name, reps, new BigDecimal(kg), null, null);
    }

    @Test
    void liftsCompareFirstAndLastSessionOfEachExercise() {
        LocalDate d = LocalDate.of(2026, 11, 1);
        List<CoachInput.Lift> lifts = CoachContext.lifts(List.of(
            workout(d.plusDays(14), set("squat", "Squat con bilanciere", 5, "70"), set("bench-press", "Panca piana con bilanciere", 8, "60")),
            workout(d, set("squat", "Squat con bilanciere", 8, "60"), set("squat", "Squat con bilanciere", 15, "70"),
                set("bench-press", "Panca piana con bilanciere", 8, "60.2")),
            workout(d.plusDays(7), set("pull-up", "Trazioni alla sbarra", 8, "0"))));

        // Squat: da 60 × (1 + 8/30) = 76 a 70 × (1 + 5/30) = 81,7. La serie da 15 non conta; la panca
        // cambia meno di 1 kg; le trazioni a corpo libero non hanno carico.
        assertEquals(1, lifts.size());
        assertEquals("Squat con bilanciere", lifts.get(0).name());
        assertEquals(76.0, lifts.get(0).fromKg());
        assertEquals(81.7, lifts.get(0).toKg());
    }

    @Test
    void atMostThreeLiftsWithTheBiggestChanges() {
        LocalDate d = LocalDate.of(2026, 11, 1);
        List<CoachInput.Lift> lifts = CoachContext.lifts(List.of(
            workout(d, set("a", "A", 1, "50"), set("b", "B", 1, "50"), set("c", "C", 1, "50"), set("e", "E", 1, "50")),
            workout(d.plusDays(7), set("a", "A", 1, "52"), set("b", "B", 1, "60"), set("c", "C", 1, "45"), set("e", "E", 1, "55"))));
        assertEquals(List.of("B", "C", "E"), lifts.stream().map(CoachInput.Lift::name).toList());
        assertTrue(lifts.size() <= CoachContext.MAX_LIFTS);
    }
}
