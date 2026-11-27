package com.aifitness.coach;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Regole del coach su alimentazione e allenamenti, e loro unione con i suggerimenti sul peso. */
class DataRulesTest {

    private static final LocalDate FRIDAY = LocalDate.of(2026, 11, 27);
    private static final LocalDate TUESDAY = LocalDate.of(2026, 11, 24);
    private final RuleBasedCoachClient coach = new RuleBasedCoachClient();

    private static CoachInput input(LocalDate today, String goal, CoachInput.Nutrition n, CoachInput.Training t) {
        List<CoachInput.Point> weights = List.of(
            new CoachInput.Point(today.minusDays(21), new BigDecimal("80.0"), new BigDecimal("90"), null, null),
            new CoachInput.Point(today.minusDays(14), new BigDecimal("79.8"), null, null, null),
            new CoachInput.Point(today.minusDays(7), new BigDecimal("79.5"), null, null, null),
            new CoachInput.Point(today, new BigDecimal("79.3"), new BigDecimal("89"), null, null));
        return new CoachInput(today, 30, 180, new BigDecimal("79.3"), goal, "INTERMEDIATE", 3, weights, n, t);
    }

    private static CoachInput.Nutrition nutrition(int days, double kcal, double protein) {
        return new CoachInput.Nutrition(7, days, kcal, protein, 220, 70, 2000, 160, 2500, "FORMULA");
    }

    private static CoachInput.Training training(double avg, int thisWeek, int planSessions, int planDone, LocalDate last,
                                                List<CoachInput.Lift> lifts) {
        return new CoachInput.Training(4, avg, thisWeek, 3, planSessions, planDone, lifts, last);
    }

    private static final CoachInput.Training ON_TRACK = training(3, 2, 3, 2, FRIDAY.minusDays(1), List.of());

    private List<String> titles(CoachInput in) {
        return coach.generate(in).advice().suggestions().stream().map(CoachAdvice.Suggestion::title).toList();
    }

    @Test
    void caloriesAboveTargetWhileLosingWeight() {
        List<String> t = titles(input(TUESDAY, "WEIGHT_LOSS", nutrition(5, 2400, 150), ON_TRACK));
        assertEquals("Calorie sopra l'obiettivo", t.get(0));
        // Il consiglio generico sulle proteine non si ripete quando c'è già un consiglio sui pasti.
        assertFalse(t.contains("Proteine a ogni pasto"));
        assertTrue(t.size() <= DataRules.MAX_SUGGESTIONS);
    }

    @Test
    void lowProteinAndLowCaloriesForMuscleGain() {
        CoachAdvice a = coach.generate(input(TUESDAY, "MUSCLE_GAIN", nutrition(4, 1700, 110), ON_TRACK)).advice();
        List<String> t = a.suggestions().stream().map(CoachAdvice.Suggestion::title).toList();
        assertEquals(List.of("Mangia di più", "Più proteine"), t.subList(0, 2));
        assertTrue(a.suggestions().get(1).detail().contains("110 g su 160"));
        assertTrue(a.observations().stream().anyMatch(o -> o.startsWith("Alimentazione: in media 1700 kcal e 110 g")), a.observations().toString());
    }

    @Test
    void tooFewLoggedDaysAsksToLogMeals() {
        List<String> t = titles(input(TUESDAY, "MAINTENANCE", nutrition(1, 2100, 100), ON_TRACK));
        assertEquals("Registra i pasti", t.get(0));
        assertFalse(t.contains("Più proteine"));
    }

    @Test
    void goodNutritionGivesNoNutritionAdvice() {
        List<String> t = titles(input(TUESDAY, "WEIGHT_LOSS", nutrition(6, 2050, 150), ON_TRACK));
        assertTrue(t.stream().noneMatch(s -> s.startsWith("Calorie") || s.equals("Più proteine") || s.equals("Registra i pasti")));
    }

    @Test
    void trainingConsistencyAndPlanCompletion() {
        CoachInput.Training behind = training(1.5, 0, 3, 0, FRIDAY.minusDays(9), List.of());
        List<String> friday = titles(input(FRIDAY, "MAINTENANCE", nutrition(6, 2000, 160), behind));
        assertTrue(friday.contains("Più costanza"));
        assertTrue(friday.contains("Completa la settimana"));

        // A inizio settimana non si chiede ancora di completarla.
        assertFalse(titles(input(TUESDAY, "MAINTENANCE", nutrition(6, 2000, 160), behind)).contains("Completa la settimana"));
    }

    @Test
    void newUsersAreInvitedToCreateOrStartThePlan() {
        assertTrue(titles(input(TUESDAY, "MAINTENANCE", null, training(0, 0, 0, 0, null, List.of()))).contains("Crea il tuo piano"));
        assertTrue(titles(input(TUESDAY, "MAINTENANCE", null, training(0, 0, 3, 0, null, List.of()))).contains("Inizia il piano"));
    }

    @Test
    void liftsAppearInObservationsAndDecliningLoadsSuggestRecovery() {
        CoachInput.Training up = training(3, 2, 0, 0, FRIDAY, List.of(new CoachInput.Lift("Squat con bilanciere", 70, 76)));
        CoachAdvice a = coach.generate(input(TUESDAY, "MUSCLE_GAIN", null, up)).advice();
        assertTrue(a.observations().contains("Squat con bilanciere: massimale stimato da 70 a 76 kg nelle ultime settimane."));

        CoachInput.Training down = training(3, 2, 0, 0, FRIDAY, List.of(new CoachInput.Lift("Panca piana con bilanciere", 80, 75)));
        assertTrue(titles(input(TUESDAY, "MUSCLE_GAIN", null, down)).contains("Cura il recupero"));
    }

    @Test
    void withoutDiaryAndTrainingTheAdviceIsUnchanged() {
        CoachInput plain = input(TUESDAY, "WEIGHT_LOSS", null, null);
        assertEquals(coach.generate(new CoachInput(plain.today(), plain.age(), plain.heightCm(), plain.weightKg(), plain.goal(),
            plain.experienceLevel(), plain.trainingDaysPerWeek(), plain.measurements())).advice(), coach.generate(plain).advice());
    }
}
