package com.aifitness.checkin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

class CheckInCalculatorTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 23);

    private static CheckInCalculator.Input input(String goal, double[] kcal, double[] protein, List<Double> week,
                                                 List<Double> prev, int sessions, Integer previousCalories, Integer menuKcal) {
        return new CheckInCalculator.Input(MONDAY, goal, kcal, protein, week, prev, sessions, 4, sessions * 60, 2200, 140,
            "OBSERVED", 2700, new BigDecimal("-0.5"), previousCalories, menuKcal);
    }

    private static double[] all(double v) {
        return new double[] {v, v, v, v, v, v, v};
    }

    @Test
    void goodWeekGetsHighlightsAndNoSuggestions() {
        var c = CheckInCalculator.calculate(input("WEIGHT_LOSS", all(2200), all(145), List.of(90.0, 89.8, 89.6),
            List.of(90.4, 90.2), 4, 2200, 2210));
        assertEquals(MONDAY.plusDays(6), c.weekEnd());
        assertEquals(7, c.nutrition().daysLogged());
        assertEquals(7, c.nutrition().daysOnTarget());
        assertEquals(new BigDecimal("-0.50"), c.weight().changeKg());
        assertFalse(c.menuOutdated());
        assertTrue(c.suggestions().isEmpty(), c.suggestions().toString());
        assertTrue(c.highlights().stream().anyMatch(h -> h.contains("tutti i 7 giorni")));
        assertTrue(c.highlights().stream().anyMatch(h -> h.contains("Proteine centrate")));
        assertTrue(c.highlights().stream().anyMatch(h -> h.contains("in calo di 0,5 kg")));
        assertTrue(c.highlights().stream().anyMatch(h -> h.contains("(4/4)")));
    }

    @Test
    void weakWeekGetsConcreteSuggestionsAndAtMostFour() {
        double[] kcal = {2900, 0, 3000, 0, 0, 500, 0}; // 3 giorni registrati, 2 completi; il giorno da 500 non conta per le medie
        double[] protein = {90, 0, 100, 0, 0, 20, 0};
        var c = CheckInCalculator.calculate(input("WEIGHT_LOSS", kcal, protein, List.of(91.0), List.of(), 1, 2500, 2600));
        assertEquals(3, c.nutrition().daysLogged());
        assertEquals(2, c.nutrition().completeDays());
        assertEquals(2950, c.nutrition().avgKcal());
        assertEquals(95, c.nutrition().avgProteinG());
        assertNull(c.weight().changeKg());
        assertTrue(c.menuOutdated());
        assertEquals(CheckInCalculator.MAX_SUGGESTIONS, c.suggestions().size());
        assertTrue(c.suggestions().get(0).startsWith("Hai registrato i pasti in 3 giorni"));
        assertTrue(c.suggestions().stream().anyMatch(s -> s.startsWith("Proteine in media 95 g su 140 g")));
        // L'obiettivo è cambiato dall'ultimo check-in: si spiega il perché.
        assertTrue(c.highlights().get(0).contains("da 2.500 a 2.200 kcal"), c.highlights().toString());
        assertTrue(c.highlights().get(0).contains("fabbisogno reale"));
    }

    @Test
    void weightTrendIsJudgedAgainstTheGoal() {
        var tooFast = CheckInCalculator.calculate(input("WEIGHT_LOSS", all(2200), all(150), List.of(88.0, 88.2), List.of(89.6, 89.4), 4, null, null));
        assertTrue(tooFast.suggestions().stream().anyMatch(s -> s.contains("più di 1 kg")));
        var gainDown = CheckInCalculator.calculate(input("MUSCLE_GAIN", all(2200), all(150), List.of(70.0, 70.1), List.of(70.4, 70.5), 4, null, null));
        assertTrue(gainDown.suggestions().stream().anyMatch(s -> s.contains("leggero surplus")));
        var gainLow = CheckInCalculator.calculate(input("MUSCLE_GAIN", all(1800), all(150), List.of(70.4), List.of(70.0), 4, null, null));
        assertTrue(gainLow.suggestions().stream().anyMatch(s -> s.startsWith("Calorie in media 1.800 su 2.200")));
    }
}
