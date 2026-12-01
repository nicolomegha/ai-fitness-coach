package com.aifitness.nutrition;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Lista della spesa dal menu settimanale: quantità sommate sui giorni scelti, cibi cotti convertiti nel peso da
 * comprare, voci raggruppate per reparto e quantità in unità comode (pezzi, litri, kg).
 */
@Service
public class ShoppingListService {

    /** Reparti nell'ordine di un supermercato. */
    static final List<String> CATEGORIES = List.of("Frutta e verdura", "Pane, pasta e cereali", "Carne e pesce",
        "Latticini e uova", "Legumi, tofu e frutta secca", "Condimenti e dispensa", "Bevande", "Altro");

    /** Peso da comprare per i cibi indicati cotti: nome crudo e fattore (crudo = cotto × fattore). */
    private record Raw(String name, double factor) {}

    private static final Map<String, Raw> COOKED = Map.of(
        "Pasta di semola (cotta)", new Raw("Pasta di semola (cruda)", 0.5),
        "Riso bianco (cotto)", new Raw("Riso bianco (crudo)", 0.4),
        "Lenticchie (cotte)", new Raw("Lenticchie secche", 0.4));

    private static final Set<String> PRODUCE = Set.of("patate", "mela", "banana", "arancia", "pera", "fragole", "kiwi",
        "mirtilli", "uva", "ananas", "avocado", "insalata", "pomodori", "zucchine", "broccoli", "spinaci", "carote",
        "peperoni", "melanzane", "finocchi", "funghi", "cavolfiore", "fagiolini");
    private static final Set<String> GRAINS = Set.of("riso", "gallette", "quinoa", "pasta", "pane", "fette", "fiocchi",
        "corn", "muesli", "farro", "cous", "biscotti", "pizza");
    private static final Set<String> LEGUMES = Set.of("ceci", "lenticchie", "fagioli", "piselli", "tofu", "datteri");
    private static final Set<String> DRINKS = Set.of("succo", "caffè", "birra", "vino", "bevanda");
    private static final Set<String> LIQUIDS = Set.of("latte", "bevanda", "succo", "birra", "vino");

    private final MealPlanRepository plans;
    private final BaseFoodCatalog catalog;
    private final ObjectMapper json;

    public ShoppingListService(MealPlanRepository plans, BaseFoodCatalog catalog, ObjectMapper json) {
        this.plans = plans;
        this.catalog = catalog;
        this.json = json;
    }

    /** @param quantity testo da mostrare ("1,2 kg", "6 uova", "1,5 l") */
    public record Item(String name, double grams, String quantity) {}

    public record Group(String category, List<Item> items) {}

    public record ShoppingList(UUID planId, List<Integer> days, List<Group> groups) {}

    /** @param days giorni del menu (1 = lunedì); vuoto = tutta la settimana */
    @Transactional(readOnly = true)
    public ShoppingList build(UUID userId, List<Integer> days) {
        MealPlan plan = plans.findFirstByUserIdOrderByCreatedAtDesc(userId).orElseThrow(MealPlanService.PlanNotFoundException::new);
        MealPlanContent content;
        try {
            content = json.readValue(plan.getContent(), MealPlanContent.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Corrupted meal plan " + plan.getId(), e);
        }
        List<Integer> chosen = days == null || days.isEmpty() ? List.of(1, 2, 3, 4, 5, 6, 7)
            : days.stream().filter(d -> d >= 1 && d <= 7).distinct().sorted().toList();
        return new ShoppingList(plan.getId(), chosen, build(content, chosen));
    }

    List<Group> build(MealPlanContent content, List<Integer> days) {
        Map<String, Double> grams = new LinkedHashMap<>();
        for (MealPlanContent.Day d : content.days()) {
            if (!days.contains(d.day())) continue;
            for (MealPlanContent.Meal m : d.meals()) {
                for (MealPlanContent.Food f : m.items()) {
                    Raw raw = COOKED.get(f.name());
                    String name = raw == null ? f.name() : raw.name();
                    grams.merge(name, raw == null ? f.grams() : f.grams() * raw.factor(), Double::sum);
                }
            }
        }
        Map<String, List<Item>> byCategory = new TreeMap<>(Comparator.comparingInt(CATEGORIES::indexOf));
        grams.forEach((name, g) -> byCategory.computeIfAbsent(category(name), k -> new ArrayList<>())
            .add(new Item(name, Math.round(g), quantity(name, g))));
        List<Group> groups = new ArrayList<>();
        byCategory.forEach((cat, items) -> {
            items.sort(Comparator.comparing(Item::name));
            groups.add(new Group(cat, items));
        });
        return groups;
    }

    String category(String name) {
        Set<String> tags = catalog.tagsOf(name);
        String first = BaseFoodCatalog.words(name).stream().findFirst().orElse("");
        String lower = name.toLowerCase(Locale.ITALIAN);
        if (DRINKS.contains(first)) return "Bevande";
        if (PRODUCE.contains(first)) return "Frutta e verdura";
        if (tags.contains("MEAT") || tags.contains("FISH") || tags.contains("SHELLFISH")) return "Carne e pesce";
        if (LEGUMES.contains(first) || tags.contains("NUTS") && !lower.startsWith("crema") || tags.contains("SOY")) {
            return "Legumi, tofu e frutta secca";
        }
        if (GRAINS.contains(first)) return "Pane, pasta e cereali";
        if (tags.contains("DAIRY") && !lower.startsWith("burro") && !lower.startsWith("crema") || tags.contains("EGG")) {
            return lower.startsWith("proteine") ? "Condimenti e dispensa" : "Latticini e uova";
        }
        if (catalog.find(name).isPresent()) return "Condimenti e dispensa";
        return "Altro";
    }

    /** Quantità arrotondata per eccesso, in unità comode. */
    static String quantity(String name, double grams) {
        String lower = name.toLowerCase(Locale.ITALIAN);
        if (lower.startsWith("uova intere")) {
            long eggs = Math.max(1, Math.round(Math.ceil(grams / 55.0)));
            return eggs + (eggs == 1 ? " uovo" : " uova");
        }
        boolean liquid = LIQUIDS.stream().anyMatch(lower::startsWith);
        if (grams >= 1000) {
            return String.format(Locale.ITALIAN, "%.1f %s", Math.ceil(grams / 100.0) / 10.0, liquid ? "l" : "kg").replace(",0 ", " ");
        }
        long rounded = (long) (Math.ceil(grams / 10.0) * 10);
        return rounded + (liquid ? " ml" : " g");
    }
}
