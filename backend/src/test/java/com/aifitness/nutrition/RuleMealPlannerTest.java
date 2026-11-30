package com.aifitness.nutrition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class RuleMealPlannerTest {

    private final BaseFoodCatalog catalog = new BaseFoodCatalog();
    private final RuleMealPlanner planner = new RuleMealPlanner(catalog);

    private static DietRules.Input input(String diet, List<String> excluded, int meals, int training, String goal, int kcal, int protein) {
        return new DietRules.Input(diet, excluded, meals, training, goal, kcal, protein);
    }

    @Test
    void everyCombinationRespectsDietAndCalories() {
        List<List<String>> exclusions = List.of(List.of(), List.of("LACTOSE"), List.of("GLUTEN"), List.of("NUTS", "EGGS"),
            List.of("LACTOSE", "GLUTEN", "NUTS", "EGGS", "FISH", "SOY"));
        int[][] targets = {{1500, 110}, {2000, 140}, {2600, 160}, {3200, 180}};
        List<String> failures = new ArrayList<>();
        for (String diet : List.of("OMNIVORE", "PESCATARIAN", "VEGETARIAN", "VEGAN")) {
            for (List<String> ex : exclusions) {
                for (int meals = 3; meals <= 5; meals++) {
                    for (int training : new int[] {0, 3, 5, 7}) {
                        for (int[] t : targets) {
                            DietRules.Input in = input(diet, ex, meals, training, "MAINTENANCE", t[0], t[1]);
                            MealPlanContent plan = planner.generate(in, 7);
                            Set<String> forbidden = RuleMealPlanner.forbidden(catalog, in);
                            String label = diet + " " + ex + " " + meals + " pasti, " + training + " allenamenti, " + t[0] + " kcal";

                            assertEquals(7, plan.days().size(), label);
                            double weekKcal = 0;
                            for (MealPlanContent.Day day : plan.days()) {
                                assertEquals(meals, day.meals().size(), label);
                                for (MealPlanContent.Meal m : day.meals()) {
                                    assertFalse(m.items().isEmpty(), label + " " + day.label() + " " + m.name());
                                    for (MealPlanContent.Food f : m.items()) {
                                        assertFalse(forbidden.contains(f.name()), label + ": " + f.name());
                                        assertTrue(f.grams() >= 5 && f.grams() % 5 == 0, label + ": " + f.name() + " " + f.grams());
                                    }
                                }
                                double deviation = Math.abs(day.totals().kcal() - day.targetKcal()) / day.targetKcal();
                                if (deviation > 0.12) failures.add(label + " " + day.label() + ": " + day.totals().kcal() + " su " + day.targetKcal());
                                weekKcal += day.totals().kcal();
                            }
                            double avgDeviation = Math.abs(weekKcal / 7 - t[0]) / t[0];
                            if (avgDeviation > 0.08) failures.add(label + ": media " + Math.round(weekKcal / 7));
                        }
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.size() + " casi fuori tolleranza, es.: " + failures.stream().limit(8).toList());
    }

    @Test
    void omnivoreMenuReachesMostOfTheProtein() {
        MealPlanContent plan = planner.generate(input("OMNIVORE", List.of(), 4, 3, "MUSCLE_GAIN", 2600, 150), 3);
        for (MealPlanContent.Day day : plan.days()) {
            assertTrue(day.totals().proteinG() >= 0.8 * 150, day.label() + ": " + day.totals().proteinG() + " g");
        }
    }

    @Test
    void trainingDaysHaveMoreCalories() {
        MealPlanContent plan = planner.generate(input("OMNIVORE", List.of(), 4, 3, "MAINTENANCE", 2200, 130), 1);
        MealPlanContent.Day monday = plan.days().get(0), tuesday = plan.days().get(1);
        assertTrue(monday.training());
        assertFalse(tuesday.training());
        assertTrue(monday.targetKcal() > tuesday.targetKcal());
    }

    @Test
    void mealsHaveTheExpectedStructureAndVariety() {
        MealPlanContent plan = planner.generate(input("OMNIVORE", List.of(), 5, 3, "WEIGHT_LOSS", 1900, 140), 11);
        MealPlanContent.Day day = plan.days().get(2);
        assertEquals(List.of("BREAKFAST", "SNACK", "LUNCH", "SNACK", "DINNER"), day.meals().stream().map(MealPlanContent.Meal::meal).toList());
        // Pranzo: verdura e olio, oltre a proteina e carboidrato.
        List<String> lunch = day.meals().get(2).items().stream().map(MealPlanContent.Food::name).toList();
        assertTrue(lunch.contains("Olio extravergine d'oliva"), lunch.toString());
        assertEquals(4, lunch.size());
        // Pranzo e cena con fonti proteiche diverse; giorni diversi tra loro.
        assertNotEquals(lunch.get(0), day.meals().get(4).items().get(0).name());
        assertNotEquals(plan.days().get(0).meals().get(2).items().get(0).name(), plan.days().get(1).meals().get(2).items().get(0).name());
        // Un altro piano (seme diverso) propone alimenti diversi.
        assertNotEquals(plan.days(), planner.generate(input("OMNIVORE", List.of(), 5, 3, "WEIGHT_LOSS", 1900, 140), 12).days());
        assertFalse(plan.tips().isEmpty());
    }

    @Test
    void veganMenuMentionsB12() {
        MealPlanContent plan = planner.generate(input("VEGAN", List.of(), 4, 2, "MAINTENANCE", 2000, 110), 0);
        assertTrue(plan.tips().stream().anyMatch(t -> t.contains("B12")));
        assertTrue(plan.summary().startsWith("Menu vegano"));
    }
}
