package com.aifitness.training;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.aifitness.training.PlanContent.PlanExercise;
import com.aifitness.training.PlanContent.Session;
import com.aifitness.training.TrainingPreferencesService.Activity;
import com.aifitness.training.TrainingPreferencesService.Preferences;

class RulePlanActivitiesTest {

    private final ExerciseCatalog catalog = new ExerciseCatalog();
    private final RulePlanGenerator generator = new RulePlanGenerator(catalog);

    private static RulePlanGenerator.Input input(String level, Set<String> equipment, int minutes, Activity... activities) {
        return new RulePlanGenerator.Input("MAINTENANCE", level, List.of(activities), "boxe", equipment, minutes);
    }

    @ParameterizedTest
    @EnumSource(TrainingActivity.class)
    void everyActivityProducesValidSessionsForEveryLevelAndDuration(TrainingActivity type) {
        Set<String> equipment = Set.of("GYM", "POOL");
        for (String level : List.of("BEGINNER", "INTERMEDIATE", "ADVANCED")) {
            for (int minutes : TrainingActivity.SESSION_MINUTES) {
                PlanContent plan = generator.generate(input(level, equipment, minutes, new Activity(type.name(), 3)));
                assertEquals(3, plan.sessions().size());
                for (Session s : plan.sessions()) {
                    assertEquals(type.name(), s.type());
                    assertEquals(minutes, s.minutes());
                    assertFalse(s.exercises().isEmpty(), type + " " + level + " " + minutes);
                    for (PlanExercise e : s.exercises()) {
                        if (e.exerciseKey() != null) assertTrue(catalog.find(e.exerciseKey()).isPresent(), e.exerciseKey());
                        assertTrue(e.sets() >= 1 && !e.reps().isBlank());
                    }
                }
                assertTrue(plan.tips().size() <= 5);
            }
        }
    }

    @Test
    void combinedTypesAlternateAndKeepTheRequestedCounts() {
        PlanContent plan = generator.generate(input("INTERMEDIATE", Set.of("GYM"), 45,
            new Activity("GYM", 3), new Activity("RUNNING", 2)));
        List<String> types = plan.sessions().stream().map(Session::type).toList();
        assertEquals(List.of("GYM", "RUNNING", "GYM", "RUNNING", "GYM"), types);
        assertEquals(List.of(1, 2, 3, 4, 5), plan.sessions().stream().map(Session::day).toList());
        assertTrue(plan.title().contains("palestra con pesi e corsa"), plan.title());
        assertTrue(plan.summary().startsWith("5 sessioni a settimana (3 palestra con pesi, 2 corsa)"), plan.summary());
    }

    @Test
    void interleaveAvoidsBackToBackWhenPossible() {
        PlanContent plan = generator.generate(input("INTERMEDIATE", Set.of(), 30,
            new Activity("YOGA", 2), new Activity("HIIT", 2), new Activity("WALKING", 3)));
        List<String> types = plan.sessions().stream().map(Session::type).toList();
        for (int i = 1; i < types.size(); i++) assertNotEquals(types.get(i - 1), types.get(i), types.toString());
    }

    @Test
    void bodyweightUsesOnlyWhatIsAvailable() {
        List<String> none = keys(generator.generate(input("INTERMEDIATE", Set.of(), 60, new Activity("BODYWEIGHT", 3))));
        assertFalse(none.contains("pull-up") || none.contains("inverted-row") || none.contains("goblet-squat"), none.toString());
        assertTrue(none.contains("superman"));
        for (String k : none) assertTrue(catalog.find(k).orElseThrow().possibleWith(Set.of()), k);

        List<String> withBar = keys(generator.generate(input("INTERMEDIATE", Set.of("BAR", "DUMBBELLS"), 60, new Activity("BODYWEIGHT", 2))));
        assertTrue(withBar.contains("pull-up"));
        assertTrue(withBar.contains("goblet-squat"));

        // Trazioni e dip: poche ripetizioni anche con l'obiettivo dimagrimento.
        PlanContent loss = generator.generate(new RulePlanGenerator.Input("WEIGHT_LOSS", "INTERMEDIATE",
            List.of(new Activity("BODYWEIGHT", 2)), null, Set.of("BAR"), 45));
        loss.sessions().forEach(s -> s.exercises().stream()
            .filter(e -> List.of("pull-up", "chin-up", "dips").contains(e.exerciseKey()))
            .forEach(e -> assertEquals("5-10", e.reps(), e.name())));
        assertEquals("a, b e c", RulePlanGenerator.joinItalian(List.of("a", "b", "c")));
        assertEquals("a e b", RulePlanGenerator.joinItalian(List.of("a", "b")));
    }

    @Test
    void durationChangesVolume() {
        int short20 = generator.generate(input("ADVANCED", Set.of("GYM"), 20, new Activity("GYM", 3))).sessions().get(0).exercises().size();
        int long90 = generator.generate(input("ADVANCED", Set.of("GYM"), 90, new Activity("GYM", 3))).sessions().get(0).exercises().size();
        assertTrue(short20 < long90, short20 + " vs " + long90);

        Session hiit20 = generator.generate(input("INTERMEDIATE", Set.of(), 20, new Activity("HIIT", 1))).sessions().get(0);
        Session hiit45 = generator.generate(input("INTERMEDIATE", Set.of(), 45, new Activity("HIIT", 1))).sessions().get(0);
        assertTrue(hiit20.exercises().get(1).sets() < hiit45.exercises().get(1).sets(), "giri del circuito");

        String run30 = generator.generate(input("INTERMEDIATE", Set.of(), 30, new Activity("RUNNING", 1))).sessions().get(0).exercises().get(1).reps();
        assertEquals("20 min", run30);
    }

    @Test
    void beginnersRunWalkAndOtherUsesTheirActivity() {
        List<Session> run = generator.generate(input("BEGINNER", Set.of(), 45, new Activity("RUNNING", 3))).sessions();
        assertTrue(run.stream().anyMatch(s -> s.exercises().stream().anyMatch(e -> "run-walk".equals(e.exerciseKey()))));
        assertTrue(run.stream().noneMatch(s -> s.exercises().stream().anyMatch(e -> "interval-run".equals(e.exerciseKey()))));

        Session other = generator.generate(input("INTERMEDIATE", Set.of(), 60, new Activity("OTHER", 1))).sessions().get(0);
        assertEquals("Boxe", other.name());
        assertNull(other.exercises().get(1).exerciseKey());
        assertEquals("45 min", other.exercises().get(1).reps());
    }

    @Test
    void oldInputStillMeansGymOnly() {
        PlanContent plan = generator.generate(new RulePlanGenerator.Input(3, "MUSCLE_GAIN", "INTERMEDIATE"));
        assertEquals("Piano per aumentare la massa muscolare", plan.title());
        assertTrue(plan.sessions().stream().allMatch(s -> "GYM".equals(s.type()) && s.minutes() == 60));
    }

    // ---------------------------------------------------------------- preferenze

    private static Preferences prefs(List<Activity> activities, List<String> equipment, int minutes, String other) {
        return new Preferences(activities, other, equipment, minutes, false);
    }

    @Test
    void preferencesAreValidated() {
        Preferences ok = TrainingPreferencesService.validate(prefs(
            List.of(new Activity("GYM", 3), new Activity("OTHER", 1)), List.of("GYM", "GYM"), 45, "  <b>Tennis</b>\n "));
        assertEquals(4, ok.totalDays());
        assertEquals(List.of("GYM"), ok.equipment());
        assertEquals("bTennis/b", ok.otherActivity());
        assertTrue(ok.saved());

        assertReason("NO_ACTIVITIES", prefs(List.of(), List.of(), 45, null));
        assertReason("UNKNOWN_ACTIVITY", prefs(List.of(new Activity("CURLING", 1)), List.of(), 45, null));
        assertReason("DUPLICATE_ACTIVITY", prefs(List.of(new Activity("YOGA", 1), new Activity("YOGA", 2)), List.of(), 45, null));
        assertReason("INVALID_DAYS", prefs(List.of(new Activity("YOGA", 0)), List.of(), 45, null));
        assertReason("TOO_MANY_DAYS", prefs(List.of(new Activity("YOGA", 4), new Activity("RUNNING", 4)), List.of(), 45, null));
        assertReason("INVALID_DURATION", prefs(List.of(new Activity("YOGA", 1)), List.of(), 50, null));
        assertReason("UNKNOWN_EQUIPMENT", prefs(List.of(new Activity("YOGA", 1)), List.of("TRAMPOLINE"), 45, null));
        assertReason("MISSING_EQUIPMENT_GYM", prefs(List.of(new Activity("GYM", 1)), List.of("DUMBBELLS"), 45, null));
        assertReason("MISSING_EQUIPMENT_SWIMMING", prefs(List.of(new Activity("SWIMMING", 1)), List.of("GYM"), 45, null));
        assertReason("OTHER_ACTIVITY_REQUIRED", prefs(List.of(new Activity("OTHER", 1)), List.of(), 45, " "));
        // Ciclismo: bici propria oppure cyclette in palestra.
        TrainingPreferencesService.validate(prefs(List.of(new Activity("CYCLING", 1)), List.of("GYM"), 45, null));
    }

    private static void assertReason(String reason, Preferences p) {
        var e = assertThrows(TrainingPreferencesService.InvalidPreferencesException.class, () -> TrainingPreferencesService.validate(p));
        assertEquals(reason, e.reason());
    }

    private static List<String> keys(PlanContent plan) {
        List<String> out = new ArrayList<>();
        plan.sessions().forEach(s -> s.exercises().forEach(e -> out.add(e.exerciseKey())));
        return out;
    }
}
