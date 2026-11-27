package com.aifitness.nutrition;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.nutrition.NutritionDtos.DayResponse;
import com.aifitness.nutrition.NutritionDtos.DaySummary;
import com.aifitness.nutrition.NutritionDtos.EntryResponse;
import com.aifitness.nutrition.NutritionDtos.HistoryResponse;
import com.aifitness.nutrition.NutritionDtos.SearchResponse;
import com.aifitness.nutrition.NutritionDtos.Totals;
import com.aifitness.targets.TargetCalculator;
import com.aifitness.targets.TargetsService;

@Service
public class NutritionService {

    static final ZoneId ZONE = ZoneId.of("Europe/Rome");
    static final int BASE_RESULTS = 8;
    static final int RECENT_RESULTS = 6;
    /** Sotto questa lunghezza la ricerca resta locale: poche lettere danno troppi prodotti. */
    static final int MIN_PRODUCT_QUERY = 3;

    private final FoodEntryRepository entries;
    private final BaseFoodCatalog catalog;
    private final OpenFoodFactsClient off;
    private final TargetsService targets;
    private final Clock clock;

    public NutritionService(FoodEntryRepository entries, BaseFoodCatalog catalog, OpenFoodFactsClient off,
                            TargetsService targets, Clock clock) {
        this.entries = entries;
        this.catalog = catalog;
        this.off = off;
        this.targets = targets;
        this.clock = clock;
    }

    public LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    @Transactional
    public EntryResponse add(UUID userId, FoodEntryRequest request) {
        // Un giorno di margine: il fuso del telefono può essere avanti rispetto a Roma.
        if (request.eatenOn().isAfter(today().plusDays(1))) {
            throw new FutureDateException();
        }
        return EntryResponse.from(entries.save(new FoodEntry(userId, request)));
    }

    @Transactional
    public boolean delete(UUID userId, UUID entryId) {
        return entries.findByIdAndUserId(entryId, userId)
            .map(e -> {
                entries.delete(e);
                return true;
            })
            .orElse(false);
    }

    @Transactional(readOnly = true)
    public DayResponse day(UUID userId, LocalDate date) {
        List<FoodEntry> list = entries.findByUserIdAndEatenOnOrderByCreatedAtAsc(userId, date);
        return new DayResponse(date, list.stream().map(EntryResponse::from).toList(), Totals.of(list),
            targetsOrNull(userId));
    }

    @Transactional(readOnly = true)
    public HistoryResponse history(UUID userId, int days) {
        LocalDate to = today();
        LocalDate from = to.minusDays(days - 1L);
        Map<LocalDate, List<FoodEntry>> byDay = new TreeMap<>();
        for (FoodEntry e : entries.findByUserIdAndEatenOnBetweenOrderByEatenOnAsc(userId, from, to)) {
            byDay.computeIfAbsent(e.getEatenOn(), d -> new ArrayList<>()).add(e);
        }
        List<DaySummary> summaries = byDay.entrySet().stream()
            .map(d -> new DaySummary(d.getKey(), d.getValue().size(), Totals.of(d.getValue())))
            .toList();
        return new HistoryResponse(from, to, summaries, average(summaries), targetsOrNull(userId));
    }

    /** Alimenti di base, già usati dall'utente e (se la ricerca è abbastanza lunga) prodotti confezionati. */
    @Transactional(readOnly = true)
    public SearchResponse search(UUID userId, String query) {
        List<FoodItem> base = catalog.search(query, BASE_RESULTS);
        List<String> terms = BaseFoodCatalog.words(query);
        List<FoodItem> recent = recentFoods(userId).stream()
            .filter(f -> {
                List<String> words = BaseFoodCatalog.words(f.name() + " " + (f.brand() == null ? "" : f.brand()));
                return terms.stream().allMatch(t -> words.stream().anyMatch(w -> w.startsWith(t)));
            })
            .limit(RECENT_RESULTS)
            .toList();

        List<FoodItem> products = List.of();
        boolean unavailable = false;
        if (query.trim().length() >= MIN_PRODUCT_QUERY) {
            try {
                products = off.search(query);
            } catch (OpenFoodFactsClient.UnavailableException e) {
                unavailable = true;
            }
        }
        return new SearchResponse(base, recent, products, unavailable);
    }

    public Optional<FoodItem> product(String code) {
        return off.product(code);
    }

    /**
     * Alimenti già registrati, dal più recente, senza doppioni (stesso nome e marca). Solo quelli con
     * i grammi: servono per ricavare i valori per 100 g e proporre la stessa porzione.
     */
    @Transactional(readOnly = true)
    public List<FoodItem> recentFoods(UUID userId) {
        Map<String, FoodItem> unique = new LinkedHashMap<>();
        for (FoodEntry e : entries.findTop100ByUserIdOrderByCreatedAtDesc(userId)) {
            if (e.getGrams() == null || e.getGrams().signum() <= 0) continue;
            String key = (e.getName() + "|" + (e.getBrand() == null ? "" : e.getBrand())).toLowerCase();
            unique.putIfAbsent(key, toItem(e));
        }
        return List.copyOf(unique.values());
    }

    private static FoodItem toItem(FoodEntry e) {
        double factor = 100.0 / e.getGrams().doubleValue();
        return new FoodItem(e.getSource(), e.getSourceRef(), e.getName(), e.getBrand(), e.getGrams().doubleValue(),
            new FoodItem.Per100g(per100(e.getKcal(), factor), per100(e.getProteinG(), factor),
                per100(e.getCarbsG(), factor), per100(e.getFatG(), factor),
                e.getFiberG() == null ? null : per100(e.getFiberG(), factor)),
            false);
    }

    private static double per100(BigDecimal value, double factor) {
        return Math.round(value.doubleValue() * factor * 10) / 10.0;
    }

    private static Totals average(List<DaySummary> days) {
        if (days.isEmpty()) return null;
        BigDecimal n = BigDecimal.valueOf(days.size());
        BigDecimal kcal = BigDecimal.ZERO, p = BigDecimal.ZERO, c = BigDecimal.ZERO, f = BigDecimal.ZERO,
            fib = BigDecimal.ZERO;
        for (DaySummary d : days) {
            kcal = kcal.add(d.totals().kcal());
            p = p.add(d.totals().proteinG());
            c = c.add(d.totals().carbsG());
            f = f.add(d.totals().fatG());
            fib = fib.add(d.totals().fiberG());
        }
        return new Totals(div(kcal, n), div(p, n), div(c, n), div(f, n), div(fib, n));
    }

    private static BigDecimal div(BigDecimal v, BigDecimal n) {
        return v.divide(n, 1, RoundingMode.HALF_UP);
    }

    private TargetCalculator.Targets targetsOrNull(UUID userId) {
        return targets.findTargets(userId).orElse(null);
    }

    public static class FutureDateException extends RuntimeException {
        public FutureDateException() {
            super("eatenOn cannot be in the future");
        }
    }
}
