package com.aifitness.nutrition;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Struttura comune dei menu (regole o AI): alimenti ammessi da dieta ed esclusioni, pasti della giornata,
 * giorni di allenamento e obiettivi di ogni giorno.
 */
public final class DietRules {

    private DietRules() {}

    /** Preferenze e obiettivi da cui si costruisce il menu. */
    public record Input(String dietType, List<String> excludedFoods, int mealsPerDay, int trainingDaysPerWeek,
                        String goal, int targetKcal, int targetProteinG) {}

    /** Etichette degli alimenti vietate da ogni tipo di dieta. */
    static final Map<String, Set<String>> DIET_EXCLUDES = Map.of(
        "OMNIVORE", Set.of(),
        "PESCATARIAN", Set.of("MEAT"),
        "VEGETARIAN", Set.of("MEAT", "FISH", "SHELLFISH"),
        "VEGAN", Set.of("MEAT", "FISH", "SHELLFISH", "DAIRY", "EGG", "HONEY"));

    /** Esclusioni scelte dall'utente -> etichette degli alimenti. */
    static final Map<String, Set<String>> EXCLUSION_TAGS = Map.of(
        "LACTOSE", Set.of("DAIRY"),
        "GLUTEN", Set.of("GLUTEN"),
        "NUTS", Set.of("NUTS"),
        "EGGS", Set.of("EGG"),
        "FISH", Set.of("FISH", "SHELLFISH"),
        "SHELLFISH", Set.of("SHELLFISH"),
        "SOY", Set.of("SOY"));

    /** Alimenti dell'elenco mai proposti nei menu: già cotti (doppioni), piatti pronti, alcolici, condimenti dolci. */
    static final Set<String> NEVER = Set.of("Pasta di semola (cotta)", "Riso bianco (cotto)", "Pizza margherita",
        "Birra", "Vino rosso", "Zucchero", "Crema spalmabile alle nocciole", "Burro", "Biscotti secchi", "Caffè espresso",
        "Succo d'arancia", "Cioccolato fondente 70%", "Salmone affumicato", "Prosciutto crudo", "Lonza di maiale",
        "Macinato di manzo magro", "Tonno sott'olio (sgocciolato)", "Passata di pomodoro", "Datteri secchi",
        "Proteine in polvere (whey)", "Latte intero", "Yogurt bianco intero", "Corn flakes");

    public static Set<String> forbiddenTags(Input in) {
        Set<String> tags = new HashSet<>(DIET_EXCLUDES.getOrDefault(in.dietType(), Set.of()));
        tags.add("ALCOHOL");
        for (String code : in.excludedFoods()) tags.addAll(EXCLUSION_TAGS.getOrDefault(code, Set.of()));
        return tags;
    }

    /** Alimenti dell'elenco interno adatti a questa persona. */
    public static List<FoodItem> allowedFoods(BaseFoodCatalog catalog, Input in) {
        Set<String> forbidden = forbiddenTags(in);
        return catalog.all().stream()
            .filter(f -> !NEVER.contains(f.name()))
            .filter(f -> catalog.tagsOf(f.name()).stream().noneMatch(forbidden::contains))
            .toList();
    }

    /** Pasti della giornata con la quota di calorie (e proteine) di ognuno. */
    public record Slot(String meal, String name, double share) {}

    public static List<Slot> slots(int mealsPerDay) {
        return switch (mealsPerDay) {
            case 3 -> List.of(new Slot("BREAKFAST", "Colazione", 0.25), new Slot("LUNCH", "Pranzo", 0.40),
                new Slot("DINNER", "Cena", 0.35));
            case 5 -> List.of(new Slot("BREAKFAST", "Colazione", 0.20), new Slot("SNACK", "Spuntino di metà mattina", 0.10),
                new Slot("LUNCH", "Pranzo", 0.30), new Slot("SNACK", "Spuntino del pomeriggio", 0.10),
                new Slot("DINNER", "Cena", 0.30));
            default -> List.of(new Slot("BREAKFAST", "Colazione", 0.25), new Slot("LUNCH", "Pranzo", 0.35),
                new Slot("SNACK", "Spuntino", 0.10), new Slot("DINNER", "Cena", 0.30));
        };
    }

    static final List<String> DAY_LABELS = List.of("Lunedì", "Martedì", "Mercoledì", "Giovedì", "Venerdì", "Sabato", "Domenica");

    /** Giorni di allenamento (1 = lunedì) distribuiti nella settimana con riposi in mezzo. */
    public static Set<Integer> trainingDays(int perWeek) {
        return switch (Math.max(0, Math.min(7, perWeek))) {
            case 0 -> Set.of();
            case 1 -> Set.of(3);
            case 2 -> Set.of(2, 5);
            case 3 -> Set.of(1, 3, 5);
            case 4 -> Set.of(1, 2, 4, 5);
            case 5 -> Set.of(1, 2, 3, 5, 6);
            case 6 -> Set.of(1, 2, 3, 4, 5, 6);
            default -> Set.of(1, 2, 3, 4, 5, 6, 7);
        };
    }

    /** Calorie in più nei giorni di allenamento (dai carboidrati). */
    static final int TRAINING_EXTRA_KCAL = 150;

    public record DayTarget(int day, String label, boolean training, int kcal, int proteinG) {}

    /**
     * Obiettivi dei 7 giorni: +150 kcal nei giorni di allenamento, compensate nei giorni di riposo, così la
     * media della settimana resta l'obiettivo giornaliero. Le proteine restano uguali ogni giorno.
     */
    public static List<DayTarget> dayTargets(Input in) {
        Set<Integer> training = trainingDays(in.trainingDaysPerWeek());
        int n = training.size();
        double restDelta = n == 0 || n == 7 ? 0 : -(double) TRAINING_EXTRA_KCAL * n / (7 - n);
        double trainDelta = n == 0 || n == 7 ? 0 : TRAINING_EXTRA_KCAL;
        List<DayTarget> days = new ArrayList<>();
        for (int d = 1; d <= 7; d++) {
            boolean t = training.contains(d);
            int kcal = (int) (Math.round((in.targetKcal() + (t ? trainDelta : restDelta)) / 10.0) * 10);
            days.add(new DayTarget(d, DAY_LABELS.get(d - 1), t, kcal, in.targetProteinG()));
        }
        return days;
    }
}
