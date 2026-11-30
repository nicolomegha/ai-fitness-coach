package com.aifitness.nutrition;

import java.util.List;

/**
 * Menu settimanale: 7 giorni da lunedì (day = 1) a domenica. Ogni alimento è dell'elenco interno e i
 * valori (della porzione indicata) sono calcolati dal backend, mai dal modello AI.
 */
public record MealPlanContent(String title, String summary, List<Day> days, List<String> tips) {

    /**
     * @param training giorno di allenamento: un po' più di calorie (dai carboidrati), compensate nei giorni di riposo
     */
    public record Day(int day, String label, boolean training, int targetKcal, int targetProteinG, List<Meal> meals,
                      Nutrients totals) {}

    /** @param meal BREAKFAST, LUNCH, DINNER o SNACK: il pasto del diario in cui finisce con "Aggiungi al diario" */
    public record Meal(String meal, String name, List<Food> items, Nutrients totals) {}

    public record Food(String name, double grams, double kcal, double proteinG, double carbsG, double fatG, double fiberG) {}

    public record Nutrients(double kcal, double proteinG, double carbsG, double fatG, double fiberG) {

        static Nutrients sum(List<Food> foods) {
            double k = 0, p = 0, c = 0, f = 0, fib = 0;
            for (Food x : foods) {
                k += x.kcal();
                p += x.proteinG();
                c += x.carbsG();
                f += x.fatG();
                fib += x.fiberG();
            }
            return new Nutrients(r(k), r(p), r(c), r(f), r(fib));
        }

        static Nutrients sumMeals(List<Meal> meals) {
            return sum(meals.stream().flatMap(m -> m.items().stream()).toList());
        }
    }

    static double r(double v) {
        return Math.round(v * 10) / 10.0;
    }

    /** Valori della porzione di un alimento dell'elenco interno. */
    static Food food(FoodItem item, double grams) {
        double f = grams / 100.0;
        FoodItem.Per100g n = item.per100g();
        return new Food(item.name(), grams, r(n.kcal() * f), r(n.proteinG() * f), r(n.carbsG() * f), r(n.fatG() * f),
            r((n.fiberG() == null ? 0 : n.fiberG()) * f));
    }
}
