package com.aifitness.nutrition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class DietRulesTest {

    private final BaseFoodCatalog catalog = new BaseFoodCatalog();

    private static DietRules.Input input(String diet, List<String> excluded, int training) {
        return new DietRules.Input(diet, excluded, 4, training, "MAINTENANCE", 2100, 130);
    }

    private Set<String> allowed(DietRules.Input in) {
        return Set.copyOf(DietRules.allowedFoods(catalog, in).stream().map(FoodItem::name).toList());
    }

    @Test
    void dietTypesAndExclusionsFilterFoods() {
        Set<String> omnivore = allowed(input("OMNIVORE", List.of(), 3));
        assertTrue(omnivore.contains("Petto di pollo"));
        assertFalse(omnivore.contains("Birra")); // mai nei menu
        assertFalse(omnivore.contains("Pasta di semola (cotta)"));

        Set<String> vegetarian = allowed(input("VEGETARIAN", List.of(), 3));
        assertFalse(vegetarian.contains("Petto di pollo"));
        assertFalse(vegetarian.contains("Salmone fresco"));
        assertTrue(vegetarian.contains("Uova intere"));

        Set<String> vegan = allowed(input("VEGAN", List.of(), 3));
        assertFalse(vegan.contains("Uova intere"));
        assertFalse(vegan.contains("Yogurt greco 0% grassi"));
        assertFalse(vegan.contains("Miele"));
        assertTrue(vegan.contains("Tofu"));

        assertTrue(allowed(input("PESCATARIAN", List.of(), 3)).contains("Merluzzo"));
        assertFalse(allowed(input("PESCATARIAN", List.of(), 3)).contains("Manzo magro"));

        Set<String> glutenLactoseFree = allowed(input("OMNIVORE", List.of("GLUTEN", "LACTOSE"), 3));
        assertFalse(glutenLactoseFree.contains("Pasta di semola (cruda)"));
        assertFalse(glutenLactoseFree.contains("Fiocchi d'avena"));
        assertFalse(glutenLactoseFree.contains("Mozzarella"));
        assertTrue(glutenLactoseFree.contains("Riso basmati (crudo)"));
        assertFalse(allowed(input("OMNIVORE", List.of("FISH"), 3)).contains("Gamberi"));
    }

    @Test
    void weeklyAverageStaysOnTarget() {
        for (int training = 0; training <= 7; training++) {
            List<DietRules.DayTarget> days = DietRules.dayTargets(input("OMNIVORE", List.of(), training));
            assertEquals(7, days.size());
            assertEquals(training, days.stream().filter(DietRules.DayTarget::training).count());
            double avg = days.stream().mapToInt(DietRules.DayTarget::kcal).average().orElseThrow();
            assertEquals(2100, avg, 10, "allenamenti: " + training);
            assertTrue(days.stream().allMatch(d -> d.proteinG() == 130));
        }
        List<DietRules.DayTarget> three = DietRules.dayTargets(input("OMNIVORE", List.of(), 3));
        assertEquals(2250, three.get(0).kcal()); // lunedì, allenamento: +150
        assertEquals(1990, three.get(1).kcal()); // martedì, riposo: -150 × 3 / 4 ≈ -112
        assertEquals("Domenica", three.get(6).label());
    }

    @Test
    void mealSlotsCoverTheWholeDay() {
        for (int meals = 3; meals <= 5; meals++) {
            List<DietRules.Slot> slots = DietRules.slots(meals);
            assertEquals(meals, slots.size());
            assertEquals(1.0, slots.stream().mapToDouble(DietRules.Slot::share).sum(), 1e-9);
        }
    }
}
