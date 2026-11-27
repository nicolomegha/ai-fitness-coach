package com.aifitness.training;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.aifitness.training.PlanContent.PlanExercise;

class RulePlanGeneratorTest {

    private final ExerciseCatalog catalog = new ExerciseCatalog();
    private final RulePlanGenerator generator = new RulePlanGenerator(catalog);

    @Test
    void everyCombinationProducesAValidPlan() {
        for (int days = 1; days <= 7; days++) {
            for (String goal : List.of("WEIGHT_LOSS", "MAINTENANCE", "MUSCLE_GAIN")) {
                for (String level : List.of("BEGINNER", "INTERMEDIATE", "ADVANCED")) {
                    PlanContent plan = generator.generate(new RulePlanGenerator.Input(days, goal, level));
                    String label = days + "/" + goal + "/" + level;

                    assertEquals(days, plan.sessions().size(), label);
                    for (int i = 0; i < days; i++) {
                        var session = plan.sessions().get(i);
                        assertEquals(i + 1, session.day(), label);
                        assertTrue(session.exercises().size() >= 3, label + " " + session.name());
                        long distinct = session.exercises().stream().map(PlanExercise::exerciseKey).distinct().count();
                        assertEquals(session.exercises().size(), distinct, "doppioni in " + label + " " + session.name());
                        for (PlanExercise e : session.exercises()) {
                            assertTrue(catalog.find(e.exerciseKey()).isPresent(), e.exerciseKey());
                            assertEquals(catalog.find(e.exerciseKey()).get().name(), e.name());
                            assertTrue(e.sets() >= 1 && e.sets() <= 4, label);
                        }
                    }
                    assertFalse(plan.tips().isEmpty());
                }
            }
        }
    }

    @Test
    void structureFollowsTrainingDays() {
        assertTrue(names(3).stream().allMatch(n -> n.startsWith("Full body")));
        assertEquals(List.of("Parte alta A", "Parte bassa A", "Parte alta B", "Parte bassa B"), names(4));
        assertEquals("Recupero attivo", names(7).get(6));
    }

    @Test
    void beginnersGetSimplerVariantsAndFewerExercises() {
        PlanContent beginner = generator.generate(new RulePlanGenerator.Input(3, "MAINTENANCE", "BEGINNER"));
        PlanContent advanced = generator.generate(new RulePlanGenerator.Input(3, "MAINTENANCE", "ADVANCED"));

        List<String> keys = beginner.sessions().stream().flatMap(s -> s.exercises().stream()).map(PlanExercise::exerciseKey).toList();
        assertFalse(keys.contains("squat"));
        assertTrue(keys.contains("goblet-squat"));
        assertTrue(beginner.sessions().get(0).exercises().size() < advanced.sessions().get(0).exercises().size());
        assertEquals(3, beginner.sessions().get(0).exercises().get(0).sets());
        assertEquals(4, advanced.sessions().get(0).exercises().get(0).sets());
    }

    @Test
    void goalChangesRepsAndAddsCardioForWeightLoss() {
        PlanContent loss = generator.generate(new RulePlanGenerator.Input(2, "WEIGHT_LOSS", "INTERMEDIATE"));
        PlanContent gain = generator.generate(new RulePlanGenerator.Input(2, "MUSCLE_GAIN", "INTERMEDIATE"));

        assertEquals("10-15", loss.sessions().get(0).exercises().get(0).reps());
        assertEquals("cycling", loss.sessions().get(0).exercises().get(loss.sessions().get(0).exercises().size() - 1).exerciseKey());
        assertEquals("6-8", gain.sessions().get(0).exercises().get(0).reps()); // multiarticolare pesante
        assertTrue(gain.sessions().get(0).exercises().stream().noneMatch(e -> e.exerciseKey().equals("cycling")));
    }

    private List<String> names(int days) {
        return generator.generate(new RulePlanGenerator.Input(days, "MAINTENANCE", "INTERMEDIATE")).sessions().stream()
            .map(PlanContent.Session::name).toList();
    }
}
