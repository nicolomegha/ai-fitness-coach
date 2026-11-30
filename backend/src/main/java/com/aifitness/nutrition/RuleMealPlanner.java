package com.aifitness.nutrition;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.aifitness.nutrition.DietRules.DayTarget;
import com.aifitness.nutrition.DietRules.Slot;
import com.aifitness.nutrition.MealPlanContent.Day;
import com.aifitness.nutrition.MealPlanContent.Food;
import com.aifitness.nutrition.MealPlanContent.Meal;
import com.aifitness.nutrition.MealPlanContent.Nutrients;

/**
 * Menu settimanale a regole: gratuito, immediato e sempre disponibile. Ogni pasto segue uno schema
 * (colazione: carboidrato + fonte proteica + frutta; pranzo e cena: proteine + carboidrato + verdura + olio;
 * spuntino: coppia di alimenti) con alimenti scelti a rotazione fra quelli ammessi. I grammi di proteine e
 * carboidrato si calcolano per centrare le calorie del pasto e avvicinare le sue proteine.
 */
@Component
public class RuleMealPlanner {

    static final List<String> BREAKFAST_CARBS = List.of("Fiocchi d'avena", "Pane integrale", "Fette biscottate", "Muesli",
        "Gallette di riso", "Pane comune");
    static final List<String> BREAKFAST_PROTEINS = List.of("Yogurt greco 0% grassi", "Skyr", "Latte parzialmente scremato",
        "Uova intere", "Fiocchi di latte", "Yogurt greco intero", "Bevanda di soia", "Latte scremato", "Albume d'uovo", "Tofu");
    static final List<String> FRUITS = List.of("Banana", "Fragole", "Mela", "Mirtilli", "Kiwi", "Arancia", "Pera", "Ananas", "Uva");
    static final List<String> NUTS = List.of("Mandorle", "Noci", "Burro di arachidi", "Arachidi tostate");
    static final List<String> MAIN_PROTEINS = List.of("Petto di pollo", "Salmone fresco", "Ceci in scatola (sgocciolati)",
        "Petto di tacchino", "Merluzzo", "Uova intere", "Lenticchie (cotte)", "Manzo magro", "Tofu",
        "Tonno al naturale (sgocciolato)", "Orata", "Fagioli in scatola (sgocciolati)", "Gamberi",
        "Cosce di pollo (senza pelle)", "Ricotta vaccina", "Mozzarella light", "Bresaola", "Fiocchi di latte",
        "Prosciutto cotto");
    static final List<String> MAIN_CARBS = List.of("Pasta di semola (cruda)", "Riso basmati (crudo)", "Patate",
        "Pasta integrale (cruda)", "Quinoa (cruda)", "Pane integrale", "Farro (crudo)", "Riso integrale (crudo)",
        "Cous cous (crudo)", "Patate dolci", "Riso bianco (crudo)", "Pane comune", "Gallette di riso");
    static final List<String> VEGETABLES = List.of("Zucchine", "Broccoli", "Insalata verde", "Pomodori", "Spinaci",
        "Fagiolini", "Peperoni", "Carote", "Melanzane", "Cavolfiore", "Finocchi", "Funghi champignon");
    static final String OIL = "Olio extravergine d'oliva";

    /** Spuntini: coppie di alimenti con grammi di partenza, poi scalati sulle calorie dello spuntino. */
    record Pair(String a, double gramsA, String b, double gramsB) {}

    static final List<Pair> SNACKS = List.of(
        new Pair("Yogurt greco 0% grassi", 170, "Mirtilli", 80),
        new Pair("Mela", 150, "Mandorle", 20),
        new Pair("Gallette di riso", 20, "Burro di arachidi", 15),
        new Pair("Skyr", 150, "Banana", 100),
        new Pair("Pera", 150, "Noci", 15),
        new Pair("Bevanda di soia", 250, "Banana", 100),
        new Pair("Kiwi", 150, "Mandorle", 20),
        new Pair("Fiocchi di latte", 150, "Fragole", 150),
        new Pair("Arancia", 200, "Noci", 15),
        new Pair("Pane integrale", 40, "Bresaola", 40),
        new Pair("Gallette di riso", 20, "Tonno al naturale (sgocciolato)", 60),
        new Pair("Banana", 120, "Arachidi tostate", 15),
        new Pair("Mela", 150, "Yogurt greco 0% grassi", 150),
        new Pair("Uva", 150, "Tofu", 80),
        // Adatti anche alle diete più ristrette (vegana, senza glutine, lattosio, frutta secca, soia).
        new Pair("Banana", 120, "Gallette di riso", 20),
        new Pair("Gallette di riso", 20, "Avocado", 50),
        new Pair("Mela", 150, "Gallette di riso", 20));

    private final BaseFoodCatalog catalog;

    public RuleMealPlanner(BaseFoodCatalog catalog) {
        this.catalog = catalog;
    }

    /** @param seed cambia la rotazione degli alimenti: ogni nuovo piano è diverso dal precedente */
    public MealPlanContent generate(DietRules.Input in, int seed) {
        Map<String, FoodItem> allowed = DietRules.allowedFoods(catalog, in).stream()
            .collect(Collectors.toMap(FoodItem::name, Function.identity()));
        Pools p = new Pools(allowed);
        List<Slot> slots = DietRules.slots(in.mealsPerDay());

        List<Day> days = new ArrayList<>();
        for (DayTarget t : DietRules.dayTargets(in)) {
            int d = t.day() + Math.floorMod(seed, 97);
            List<Meal> meals = new ArrayList<>();
            int snackIndex = 0;
            for (int i = 0; i < slots.size(); i++) {
                Slot s = slots.get(i);
                double kcal = t.kcal() * s.share();
                double protein = t.proteinG() * proteinShare(s, slots);
                List<Portion> portions = switch (s.meal()) {
                    case "BREAKFAST" -> breakfast(p, d, kcal, protein, !"WEIGHT_LOSS".equals(in.goal()));
                    case "SNACK" -> snack(p, d * 2 + snackIndex++, kcal);
                    // Pranzo e cena con alimenti diversi nello stesso giorno.
                    default -> main(p, "LUNCH".equals(s.meal()) ? d : d + 7, kcal, protein);
                };
                List<FoodItem> sides = switch (s.meal()) {
                    case "SNACK" -> List.of();
                    case "BREAKFAST" -> rotate(p.breakfastSides(), d);
                    default -> rotate(p.sides(), d);
                };
                List<Food> items = fit(portions, kcal, sides);
                meals.add(new Meal(s.meal(), s.name(), items, Nutrients.sum(items)));
            }
            days.add(new Day(t.day(), t.label(), t.training(), t.kcal(), t.proteinG(), meals, Nutrients.sumMeals(meals)));
        }
        return new MealPlanContent(title(in), summary(in), days, tips(in));
    }

    static final List<String> SIDES = List.of("Pane integrale", "Pane comune", "Patate", "Gallette di riso",
        "Riso basmati (crudo)", "Quinoa (cruda)", "Avocado");
    static final List<String> BREAKFAST_SIDES = List.of("Pane integrale", "Pane comune", "Gallette di riso", "Fette biscottate",
        "Fiocchi d'avena", "Banana", "Avocado");

    /** Alimenti ammessi per ruolo; un ruolo senza alimenti ammessi resta vuoto e il pasto si adatta. */
    private record Pools(Map<String, FoodItem> allowed, List<FoodItem> breakfastCarbs, List<FoodItem> breakfastProteins,
                         List<FoodItem> fruits, List<FoodItem> nuts, List<FoodItem> mainProteins, List<FoodItem> mainCarbs,
                         List<FoodItem> vegetables, List<FoodItem> sides, List<FoodItem> breakfastSides, List<Pair> snacks) {
        Pools(Map<String, FoodItem> allowed) {
            this(allowed, pick(allowed, BREAKFAST_CARBS), pick(allowed, BREAKFAST_PROTEINS), pick(allowed, FRUITS),
                pick(allowed, NUTS), pick(allowed, MAIN_PROTEINS), pick(allowed, MAIN_CARBS), pick(allowed, VEGETABLES),
                pick(allowed, SIDES), pick(allowed, BREAKFAST_SIDES), SNACKS.stream().filter(x -> allowed.containsKey(x.a()) && allowed.containsKey(x.b())).toList());
        }

        private static List<FoodItem> pick(Map<String, FoodItem> allowed, List<String> names) {
            return names.stream().filter(allowed::containsKey).map(allowed::get).toList();
        }
    }

    /** La lista a partire dalla posizione {@code index}, per variare l'ordine da un giorno all'altro. */
    private static <T> List<T> rotate(List<T> list, int index) {
        if (list.isEmpty()) return list;
        int k = Math.floorMod(index, list.size());
        List<T> out = new ArrayList<>(list.subList(k, list.size()));
        out.addAll(list.subList(0, k));
        return out;
    }

    private static <T> T at(List<T> list, int index) {
        return list.isEmpty() ? null : list.get(Math.floorMod(index, list.size()));
    }

    /** Ruolo di un alimento nel pasto: decide quanto e in che ordine si può aumentare o ridurre. */
    enum Role { PROTEIN, CARB, VEG, OIL, FRUIT, NUT, SNACK, SIDE }

    /** Porzione modificabile durante la costruzione del pasto. */
    static final class Portion {
        final FoodItem food;
        final Role role;
        double grams;
        final double min, max;

        Portion(FoodItem food, Role role, double grams) {
            this.food = food;
            this.role = role;
            double s = food.servingGrams() == null ? 100 : food.servingGrams();
            switch (role) {
                case PROTEIN -> { min = s * 0.5; max = s * 3; }
                case CARB -> { min = s * 0.4; max = Math.max(s * 3, 90); }
                case OIL -> { min = 5; max = 20; }
                case NUT -> { min = 0; max = 30; }
                case FRUIT -> { min = 80; max = 250; }
                case SNACK -> { min = grams * 0.5; max = grams * 3; }
                case SIDE -> { min = 0; max = Math.max(120, s * 1.5); }
                default -> { min = grams; max = grams; } // verdura: porzione fissa
            }
            this.grams = Math.max(min, Math.min(max, Double.isFinite(grams) ? grams : s));
        }

        double kcalPerGram() {
            return food.per100g().kcal() / 100;
        }
    }

    /** Quota di proteine di un pasto: spuntini e colazione meno, pranzo e cena di più. */
    static double proteinShare(Slot s, List<Slot> slots) {
        long snacks = slots.stream().filter(x -> x.meal().equals("SNACK")).count();
        long mains = slots.stream().filter(x -> x.meal().equals("LUNCH") || x.meal().equals("DINNER")).count();
        return switch (s.meal()) {
            case "BREAKFAST" -> 0.2;
            case "SNACK" -> 0.1;
            default -> (1 - 0.2 - 0.1 * snacks) / mains;
        };
    }

    private List<Portion> breakfast(Pools p, int d, double kcal, double protein, boolean withNuts) {
        List<Portion> fixed = new ArrayList<>();
        FoodItem fruit = at(p.fruits(), d * 3);
        if (fruit != null) fixed.add(new Portion(fruit, Role.FRUIT, 120));
        FoodItem nut = withNuts ? at(p.nuts(), d) : null;
        if (nut != null) fixed.add(new Portion(nut, Role.NUT, 15));
        return solve(fixed, at(p.breakfastProteins(), d * 5), at(p.breakfastCarbs(), d), kcal, protein);
    }

    private List<Portion> main(Pools p, int d, double kcal, double protein) {
        List<Portion> fixed = new ArrayList<>();
        FoodItem veg = at(p.vegetables(), d * 5);
        if (veg != null) fixed.add(new Portion(veg, Role.VEG, 200));
        FoodItem oil = p.allowed().get(OIL);
        if (oil != null) fixed.add(new Portion(oil, Role.OIL, 10));
        return solve(fixed, at(p.mainProteins(), d * 3), at(p.mainCarbs(), d * 2), kcal, protein);
    }

    private List<Portion> snack(Pools p, int d, double kcal) {
        Pair pair = at(p.snacks(), d);
        if (pair == null) {
            FoodItem fruit = at(p.fruits(), d);
            return fruit == null ? List.of() : new ArrayList<>(List.of(new Portion(fruit, Role.FRUIT, 150)));
        }
        return new ArrayList<>(List.of(new Portion(p.allowed().get(pair.a()), Role.SNACK, pair.gramsA()),
            new Portion(p.allowed().get(pair.b()), Role.SNACK, pair.gramsB())));
    }

    /**
     * Grammi di proteina e carboidrato per avere le calorie del pasto (al netto degli alimenti fissi) e
     * avvicinare le sue proteine: sistema 2×2 entro i limiti di porzione. La rifinitura ({@link #fit})
     * sistema poi le calorie.
     */
    static List<Portion> solve(List<Portion> fixed, FoodItem proteinFood, FoodItem carbFood, double kcal, double protein) {
        List<Portion> items = new ArrayList<>();
        double k = kcal - fixed.stream().mapToDouble(x -> x.grams * x.kcalPerGram()).sum();
        double pr = protein - fixed.stream().mapToDouble(x -> x.grams * x.food.per100g().proteinG() / 100).sum();

        if (proteinFood != null && carbFood != null) {
            double a1 = proteinFood.per100g().kcal() / 100, b1 = carbFood.per100g().kcal() / 100;
            double a2 = proteinFood.per100g().proteinG() / 100, b2 = carbFood.per100g().proteinG() / 100;
            double det = a1 * b2 - b1 * a2;
            double gp = Math.abs(det) > 1e-9 ? (k * b2 - b1 * pr) / det : pr / Math.max(a2, 0.01);
            Portion protPortion = new Portion(proteinFood, Role.PROTEIN, gp);
            items.add(protPortion);
            items.add(new Portion(carbFood, Role.CARB, (k - a1 * protPortion.grams) / b1));
        } else if (proteinFood != null) {
            items.add(new Portion(proteinFood, Role.PROTEIN, k / proteinFood.per100g().kcal() * 100));
        } else if (carbFood != null) {
            items.add(new Portion(carbFood, Role.CARB, k / carbFood.per100g().kcal() * 100));
        }
        items.addAll(fixed);
        return items;
    }

    private static final List<Role> UP = List.of(Role.CARB, Role.SNACK, Role.OIL, Role.NUT, Role.SIDE, Role.PROTEIN, Role.FRUIT);
    private static final List<Role> DOWN = List.of(Role.NUT, Role.SIDE, Role.OIL, Role.CARB, Role.SNACK, Role.FRUIT, Role.PROTEIN);

    /**
     * Rifinisce le calorie del pasto: se mancano aumenta, nell'ordine, carboidrato, spuntino, olio,
     * frutta secca, un contorno (il primo dei candidati non già nel piatto) e infine la proteina; se avanzano
     * riduce nell'ordine inverso.
     * Poi arrotonda a 5 g e toglie gli alimenti rimasti a zero.
     */
    static List<Food> fit(List<Portion> portions, double kcal, List<FoodItem> sides) {
        List<Portion> list = new ArrayList<>(portions);
        boolean hasCarb = list.stream().anyMatch(x -> x.role == Role.CARB || x.role == Role.SIDE);
        sides.stream()
            .filter(side -> list.stream().noneMatch(x -> x.food.name().equals(side.name())))
            .findFirst()
            .ifPresent(side -> list.add(new Portion(side, Role.SIDE, 0)));
        double diff = kcal - total(list);
        for (Role role : diff > 0 ? UP : DOWN) {
            if (Math.abs(diff) < kcal * 0.02) break;
            // Il contorno di pane si aggiunge solo se il pasto non ha già un carboidrato da aumentare.
            if (role == Role.SIDE && diff > 0 && hasCarb && list.stream().anyMatch(x -> x.role == Role.CARB && x.grams < x.max)) continue;
            for (Portion x : list) {
                if (x.role != role) continue;
                double target = x.grams + diff / x.kcalPerGram();
                double g = Math.max(x.min, Math.min(x.max, target));
                diff -= (g - x.grams) * x.kcalPerGram();
                x.grams = g;
            }
        }
        return list.stream()
            .filter(x -> round5OrZero(x.grams) > 0)
            // Un contorno di pochi grammi (es. 15 g di riso) non ha senso in un menu: si toglie.
            .filter(x -> x.role != Role.SIDE || x.grams >= servingOf(x.food) * 0.4)
            .map(x -> MealPlanContent.food(x.food, round5OrZero(x.grams)))
            .toList();
    }

    private static double servingOf(FoodItem f) {
        return f.servingGrams() == null ? 100 : f.servingGrams();
    }

    private static double total(List<Portion> list) {
        return list.stream().mapToDouble(x -> x.grams * x.kcalPerGram()).sum();
    }

    private static double round5OrZero(double grams) {
        return Math.round(grams / 5) * 5.0;
    }

    static double round5(double grams) {
        return Math.max(5, Math.round(grams / 5) * 5.0);
    }

    private static String title(DietRules.Input in) {
        return switch (in.goal()) {
            case "WEIGHT_LOSS" -> "Menu settimanale per dimagrire";
            case "MUSCLE_GAIN" -> "Menu settimanale per aumentare la massa";
            default -> "Menu settimanale di mantenimento";
        };
    }

    private static String summary(DietRules.Input in) {
        String diet = switch (in.dietType()) {
            case "VEGAN" -> "vegano";
            case "VEGETARIAN" -> "vegetariano";
            case "PESCATARIAN" -> "pescetariano";
            default -> "onnivoro";
        };
        int training = DietRules.trainingDays(in.trainingDaysPerWeek()).size();
        return "Menu " + diet + " da " + in.mealsPerDay() + " pasti al giorno, in media " + in.targetKcal() + " kcal e "
            + in.targetProteinG() + " g di proteine"
            + (training > 0 && training < 7 ? "; nei " + training + " giorni di allenamento un po' più di carboidrati." : ".");
    }

    private static List<String> tips(DietRules.Input in) {
        List<String> tips = new ArrayList<>();
        tips.add("Pesa pasta, riso e cereali da crudi; legumi in scatola e tonno sgocciolati.");
        tips.add("Puoi scambiare pranzo e cena dello stesso giorno, o due giorni tra loro: la settimana resta in equilibrio.");
        if (in.mealsPerDay() >= 4) {
            tips.add("Nei giorni di allenamento usa lo spuntino 1-2 ore prima della sessione, oppure subito dopo.");
        }
        if ("VEGAN".equals(in.dietType())) {
            tips.add("Con una dieta vegana la vitamina B12 va integrata: chiedi consiglio al medico o al nutrizionista.");
        }
        tips.add("Bevi acqua durante tutta la giornata e varia le verdure secondo la stagione.");
        return tips;
    }

    /** Ruolo di un alimento dell'elenco nel pasto (usato anche per rifinire i menu dell'AI). */
    static Role roleOf(String name) {
        if (OIL.equals(name)) return Role.OIL;
        if (NUTS.contains(name)) return Role.NUT;
        if (FRUITS.contains(name)) return Role.FRUIT;
        if (VEGETABLES.contains(name)) return Role.VEG;
        if (MAIN_CARBS.contains(name) || BREAKFAST_CARBS.contains(name)) return Role.CARB;
        if (MAIN_PROTEINS.contains(name) || BREAKFAST_PROTEINS.contains(name)) return Role.PROTEIN;
        return Role.SNACK;
    }

    /** Contorni ammessi per un pasto, in ordine diverso a seconda del giorno. */
    static List<FoodItem> sideCandidates(Map<String, FoodItem> allowed, String meal, int day) {
        List<String> names = switch (meal) {
            case "SNACK" -> List.of();
            case "BREAKFAST" -> BREAKFAST_SIDES;
            default -> SIDES;
        };
        return rotate(names.stream().filter(allowed::containsKey).map(allowed::get).toList(), day);
    }

    /** Usato dai test: alimenti mai ammessi per questa persona. */
    static Set<String> forbidden(BaseFoodCatalog catalog, DietRules.Input in) {
        Set<String> allowed = DietRules.allowedFoods(catalog, in).stream().map(FoodItem::name).collect(Collectors.toSet());
        return catalog.all().stream().map(FoodItem::name).filter(n -> !allowed.contains(n)).collect(Collectors.toSet());
    }
}
