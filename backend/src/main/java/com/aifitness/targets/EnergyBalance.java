package com.aifitness.targets;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Fabbisogno osservato dai dati reali, con il bilancio energetico:
 * fabbisogno = calorie mangiate in media − variazione di peso al giorno × 7.700 kcal/kg.
 *
 * Funzione pura. Restituisce un risultato solo se i dati bastano:
 * <ul>
 *   <li>almeno {@value #MIN_LOGGED_DAYS} giorni registrati negli ultimi {@value #WINDOW_DAYS} (escluso oggi,
 *       ancora in corso); i giorni sotto {@value #MIN_DAY_KCAL} kcal sono considerati registrati a metà e
 *       ignorati;</li>
 *   <li>almeno due pesate a {@value #MIN_WEIGHT_SPAN_DAYS} o più giorni di distanza (pendenza da regressione).</li>
 * </ul>
 */
public final class EnergyBalance {

    static final int WINDOW_DAYS = 28;
    static final int MIN_LOGGED_DAYS = 10;
    static final double MIN_DAY_KCAL = 800;
    static final int MIN_WEIGHT_SPAN_DAYS = 10;
    static final double KCAL_PER_KG = 7700.0;

    private EnergyBalance() {}

    public record Weight(LocalDate date, double kg) {}

    /**
     * @param tdeeKcal           fabbisogno osservato
     * @param loggedDays         giorni di diario usati
     * @param avgIntakeKcal      calorie medie nei giorni usati
     * @param weightKgPerWeek    andamento del peso nel periodo
     */
    public record Observed(double tdeeKcal, int loggedDays, double avgIntakeKcal, double weightKgPerWeek) {}

    /**
     * @param kcalByDay calorie totali per giorno registrato
     * @param weights   pesate (qualsiasi ordine)
     */
    public static Optional<Observed> observe(Map<LocalDate, Double> kcalByDay, List<Weight> weights, LocalDate today) {
        LocalDate from = today.minusDays(WINDOW_DAYS);
        LocalDate to = today.minusDays(1);

        double[] intakes = kcalByDay.entrySet().stream()
            .filter(e -> !e.getKey().isBefore(from) && !e.getKey().isAfter(to) && e.getValue() >= MIN_DAY_KCAL)
            .mapToDouble(Map.Entry::getValue)
            .toArray();
        if (intakes.length < MIN_LOGGED_DAYS) return Optional.empty();

        List<Weight> inWindow = weights.stream()
            .filter(w -> !w.date().isBefore(from) && !w.date().isAfter(today))
            .sorted((a, b) -> a.date().compareTo(b.date()))
            .toList();
        if (inWindow.size() < 2) return Optional.empty();
        LocalDate first = inWindow.get(0).date();
        if (ChronoUnit.DAYS.between(first, inWindow.get(inWindow.size() - 1).date()) < MIN_WEIGHT_SPAN_DAYS) {
            return Optional.empty();
        }

        double n = inWindow.size(), sx = 0, sy = 0, sxx = 0, sxy = 0;
        for (Weight w : inWindow) {
            double x = ChronoUnit.DAYS.between(first, w.date());
            sx += x;
            sy += w.kg();
            sxx += x * x;
            sxy += x * w.kg();
        }
        double slopePerDay = (n * sxy - sx * sy) / (n * sxx - sx * sx);
        double avgIntake = java.util.Arrays.stream(intakes).average().orElseThrow();
        double tdee = avgIntake - slopePerDay * KCAL_PER_KG;

        return Optional.of(new Observed(tdee, intakes.length, avgIntake, slopePerDay * 7));
    }
}
