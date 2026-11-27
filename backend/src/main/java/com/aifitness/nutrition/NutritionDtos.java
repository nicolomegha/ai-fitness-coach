package com.aifitness.nutrition;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.aifitness.targets.TargetCalculator;

/** Risposte dell'API del diario alimentare. */
public final class NutritionDtos {

    private NutritionDtos() {}

    public record EntryResponse(
        UUID id,
        LocalDate eatenOn,
        String meal,
        String name,
        String brand,
        BigDecimal grams,
        BigDecimal kcal,
        BigDecimal proteinG,
        BigDecimal carbsG,
        BigDecimal fatG,
        BigDecimal fiberG,
        String source,
        String sourceRef,
        Instant createdAt
    ) {
        public static EntryResponse from(FoodEntry e) {
            return new EntryResponse(e.getId(), e.getEatenOn(), e.getMeal(), e.getName(), e.getBrand(), e.getGrams(),
                e.getKcal(), e.getProteinG(), e.getCarbsG(), e.getFatG(), e.getFiberG(), e.getSource(),
                e.getSourceRef(), e.getCreatedAt());
        }
    }

    /** Somme di un insieme di alimenti, arrotondate a un decimale. */
    public record Totals(BigDecimal kcal, BigDecimal proteinG, BigDecimal carbsG, BigDecimal fatG, BigDecimal fiberG) {

        public static Totals of(List<FoodEntry> entries) {
            BigDecimal kcal = BigDecimal.ZERO, p = BigDecimal.ZERO, c = BigDecimal.ZERO, f = BigDecimal.ZERO,
                fib = BigDecimal.ZERO;
            for (FoodEntry e : entries) {
                kcal = kcal.add(e.getKcal());
                p = p.add(e.getProteinG());
                c = c.add(e.getCarbsG());
                f = f.add(e.getFatG());
                if (e.getFiberG() != null) fib = fib.add(e.getFiberG());
            }
            return new Totals(r(kcal), r(p), r(c), r(f), r(fib));
        }

        private static BigDecimal r(BigDecimal v) {
            return v.setScale(1, RoundingMode.HALF_UP);
        }
    }

    /**
     * Un giorno del diario.
     *
     * @param targets obiettivi dell'utente; {@code null} se il profilo manca o è incompleto
     */
    public record DayResponse(LocalDate date, List<EntryResponse> entries, Totals totals, TargetCalculator.Targets targets) {}

    /** Totali di un giorno con almeno un alimento registrato. */
    public record DaySummary(LocalDate date, int entries, Totals totals) {}

    /**
     * Ultimi giorni.
     *
     * @param days       giorni con almeno un alimento, dal più vecchio
     * @param averages   media sui soli giorni registrati; {@code null} se non ce ne sono
     * @param targets    obiettivi attuali, per il confronto; {@code null} se non disponibili
     */
    public record HistoryResponse(LocalDate from, LocalDate to, List<DaySummary> days, Totals averages,
                                  TargetCalculator.Targets targets) {}

    public record SearchResponse(List<FoodItem> base, List<FoodItem> recent, List<FoodItem> products,
                                 boolean productsUnavailable) {}

    /** Un alimento stimato dall'AI, già riferito alla porzione indicata. */
    public record EstimatedItem(String name, BigDecimal grams, BigDecimal kcal, BigDecimal proteinG, BigDecimal carbsG,
                                BigDecimal fatG, BigDecimal fiberG) {}

    public record EstimateResponse(List<EstimatedItem> items, int remainingToday) {}
}
