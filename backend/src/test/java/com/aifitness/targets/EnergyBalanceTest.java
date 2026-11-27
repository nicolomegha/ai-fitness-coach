package com.aifitness.targets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class EnergyBalanceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 27);

    private static Map<LocalDate, Double> days(int count, double kcal) {
        Map<LocalDate, Double> map = new HashMap<>();
        for (int i = 1; i <= count; i++) map.put(TODAY.minusDays(i), kcal);
        return map;
    }

    @Test
    void tdeeIsIntakeMinusEnergyOfWeightChange() {
        // 14 giorni a 2.500 kcal e -1 kg in 14 giorni: 2.500 + 7.700 / 14 = 3.050 kcal.
        var observed = EnergyBalance.observe(days(14, 2500),
            List.of(new EnergyBalance.Weight(TODAY.minusDays(14), 80), new EnergyBalance.Weight(TODAY, 79)), TODAY).orElseThrow();

        assertEquals(3050, observed.tdeeKcal(), 0.5);
        assertEquals(14, observed.loggedDays());
        assertEquals(2500, observed.avgIntakeKcal(), 0.001);
        assertEquals(-0.5, observed.weightKgPerWeek(), 0.001);
    }

    @Test
    void stableWeightMeansTdeeEqualsIntake() {
        var observed = EnergyBalance.observe(days(12, 2200), List.of(
            new EnergyBalance.Weight(TODAY.minusDays(20), 70.4), new EnergyBalance.Weight(TODAY.minusDays(10), 70.0),
            new EnergyBalance.Weight(TODAY, 70.4)), TODAY).orElseThrow();
        assertEquals(2200, observed.tdeeKcal(), 0.5);
    }

    @Test
    void needsEnoughCompleteDays() {
        var weights = List.of(new EnergyBalance.Weight(TODAY.minusDays(14), 80), new EnergyBalance.Weight(TODAY, 79));
        assertTrue(EnergyBalance.observe(days(9, 2500), weights, TODAY).isEmpty());

        // Giorni registrati solo in parte (sotto 800 kcal) non contano.
        Map<LocalDate, Double> partial = days(9, 2500);
        partial.put(TODAY.minusDays(20), 500.0);
        assertTrue(EnergyBalance.observe(partial, weights, TODAY).isEmpty());

        // Oggi non conta: la giornata è ancora in corso.
        Map<LocalDate, Double> withToday = days(9, 2500);
        withToday.put(TODAY, 2500.0);
        assertTrue(EnergyBalance.observe(withToday, weights, TODAY).isEmpty());
    }

    @Test
    void needsWeightsFarEnoughApart() {
        assertTrue(EnergyBalance.observe(days(14, 2500),
            List.of(new EnergyBalance.Weight(TODAY.minusDays(5), 80), new EnergyBalance.Weight(TODAY, 79)), TODAY).isEmpty());
        assertTrue(EnergyBalance.observe(days(14, 2500), List.of(new EnergyBalance.Weight(TODAY, 79)), TODAY).isEmpty());
        // Pesate fuori dalla finestra di 28 giorni non contano.
        assertTrue(EnergyBalance.observe(days(14, 2500),
            List.of(new EnergyBalance.Weight(TODAY.minusDays(60), 82), new EnergyBalance.Weight(TODAY, 79)), TODAY).isEmpty());
    }
}
