package com.aifitness.coach;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class RuleBasedCoachClientTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 27);
    private final RuleBasedCoachClient coach = new RuleBasedCoachClient();

    /** Pesate settimanali che finiscono oggi, con variazione costante a settimana. */
    private static List<CoachInput.Point> weekly(double start, double perWeek, int weeks, Double waistStart) {
        List<CoachInput.Point> points = new ArrayList<>();
        for (int i = weeks; i >= 0; i--) {
            double w = start + perWeek * (weeks - i);
            BigDecimal waist = waistStart == null ? null : BigDecimal.valueOf(waistStart + perWeek * (weeks - i));
            points.add(new CoachInput.Point(TODAY.minusWeeks(i), BigDecimal.valueOf(w), waist, null, null));
        }
        return points;
    }

    private static CoachInput input(String goal, String level, int days, int height, double weight, List<CoachInput.Point> points) {
        return new CoachInput(TODAY, 31, height, BigDecimal.valueOf(weight), goal, level, days, points);
    }

    private CoachAdvice advise(CoachInput in) {
        CoachClient.Result result = coach.generate(in);
        assertEquals("rules-v1", result.model());
        CoachAdvice a = result.advice();
        assertFalse(a.summary().isBlank());
        assertTrue(a.observations().size() >= 2, "almeno 2 osservazioni");
        assertTrue(a.suggestions().size() >= 2 && a.suggestions().size() <= 4, "2-4 suggerimenti");
        return a;
    }

    @Test
    void isFree() {
        assertFalse(coach.hasCost());
    }

    @Test
    void gradualWeightLossIsPraised() {
        CoachAdvice a = advise(input("WEIGHT_LOSS", "INTERMEDIATE", 3, 180, 78, weekly(80, -0.5, 4, 90.0)));

        assertTrue(a.summary().contains("ritmo graduale"), a.summary());
        assertTrue(a.observations().get(0).contains("−0,5 kg a settimana"), a.observations().get(0));
        assertTrue(a.observations().get(1).contains("Girovita −2 cm"), a.observations().get(1));
        assertEquals("", a.caution());
    }

    @Test
    void tooFastLossTriggersCautionAndSlowDown() {
        // −1,2 kg a settimana su ~80 kg = 1,5% a settimana per 4 settimane.
        CoachAdvice a = advise(input("WEIGHT_LOSS", "INTERMEDIATE", 3, 180, 75, weekly(80, -1.2, 4, 90.0)));

        assertTrue(a.summary().contains("molto in fretta"), a.summary());
        assertTrue(a.suggestions().stream().anyMatch(s -> s.title().equals("Rallenta il ritmo")));
        assertTrue(a.caution().contains("medico"), a.caution());
    }

    @Test
    void weightGoingUpAgainstLossGoal() {
        CoachAdvice a = advise(input("WEIGHT_LOSS", "BEGINNER", 3, 175, 81, weekly(80, 0.3, 4, null)));

        assertTrue(a.summary().contains("al contrario"), a.summary());
        assertTrue(a.suggestions().stream().anyMatch(s -> s.title().equals("Prima la tecnica")));
        assertTrue(a.suggestions().stream().anyMatch(s -> s.title().equals("Misura anche il girovita")));
    }

    @Test
    void muscleGainTooFastSuggestsSmallerPortions() {
        // +0,6 kg a settimana su ~70 kg ≈ 0,85% a settimana.
        CoachAdvice a = advise(input("MUSCLE_GAIN", "ADVANCED", 5, 178, 72, weekly(70, 0.6, 4, 80.0)));

        assertTrue(a.summary().contains("velocemente"), a.summary());
        assertTrue(a.suggestions().stream().anyMatch(s -> s.title().equals("Aumento più graduale")));
        assertTrue(a.suggestions().stream().anyMatch(s -> s.title().equals("Pianifica i cicli")));
    }

    @Test
    void muscleGainWhileLosingWeightSuggestsEatingMore() {
        CoachAdvice a = advise(input("MUSCLE_GAIN", "BEGINNER", 3, 182, 73, weekly(77, -0.9, 3, 87.0)));

        assertTrue(a.summary().contains("sta scendendo"), a.summary());
        assertTrue(a.suggestions().stream().anyMatch(s -> s.title().equals("Aumenta un po' le porzioni")));
        assertTrue(a.caution().contains("medico"), a.caution());
    }

    @Test
    void maintenanceStable() {
        CoachAdvice a = advise(input("MAINTENANCE", "INTERMEDIATE", 3, 170, 65, weekly(65, 0.0, 4, 75.0)));

        assertTrue(a.summary().contains("stabile"), a.summary());
        assertTrue(a.suggestions().stream().anyMatch(s -> s.title().equals("Mantieni la routine")));
    }

    @Test
    void notEnoughDataAsksForRegularWeighIns() {
        List<CoachInput.Point> one = List.of(new CoachInput.Point(TODAY, new BigDecimal("80"), null, null, null));
        CoachAdvice a = advise(input("WEIGHT_LOSS", "INTERMEDIATE", 1, 180, 80, one));

        assertTrue(a.summary().contains("Servono almeno due pesate"), a.summary());
        assertEquals("Pesati con regolarità", a.suggestions().get(0).title());
        assertTrue(a.suggestions().stream().anyMatch(s -> s.title().equals("Aggiungi una sessione")));
        assertTrue(a.observations().stream().anyMatch(o -> o.contains("l'ultima oggi")));
    }

    @Test
    void noMeasurementsAtAll() {
        CoachAdvice a = advise(input("MAINTENANCE", "INTERMEDIATE", 3, 170, 65, List.of()));

        assertTrue(a.observations().contains("Nessuna misurazione negli ultimi 90 giorni."));
    }

    @Test
    void underweightWithLossGoalTriggersCaution() {
        // 52 kg per 180 cm → BMI 16.
        CoachAdvice a = advise(input("WEIGHT_LOSS", "INTERMEDIATE", 3, 180, 52, weekly(52.5, -0.1, 4, null)));

        assertTrue(a.caution().contains("18,5"), a.caution());
    }

    @Test
    void trendUsesRegressionNotJustEndpoints() {
        // Un picco isolato in mezzo non cambia il segno della tendenza.
        List<CoachInput.Point> pts = new ArrayList<>(weekly(80, -0.4, 4, null));
        pts.set(2, new CoachInput.Point(pts.get(2).date(), new BigDecimal("81"), null, null, null));
        RuleBasedCoachClient.Trend t = RuleBasedCoachClient.trend(input("WEIGHT_LOSS", "INTERMEDIATE", 3, 180, 78, pts));

        assertTrue(t.kgPerWeek() < 0, "tendenza in calo: " + t.kgPerWeek());
        assertNull(t.waistChange());
    }

    @Test
    void formatsNumbersInItalian() {
        assertEquals("−0,5", RuleBasedCoachClient.signed(-0.5));
        assertEquals("+1,2", RuleBasedCoachClient.signed(1.24));
        assertEquals("0", RuleBasedCoachClient.signed(0.01));
        assertEquals("80", RuleBasedCoachClient.num(80.0));
    }
}
