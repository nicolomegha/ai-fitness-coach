package com.aifitness.nutrition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

class ShoppingListServiceTest {

    private final ShoppingListService service = new ShoppingListService(mock(MealPlanRepository.class), new BaseFoodCatalog(), new ObjectMapper());

    private static MealPlanContent.Food f(String name, double grams) {
        return new MealPlanContent.Food(name, grams, 0, 0, 0, 0, 0);
    }

    private static MealPlanContent.Day day(int n, MealPlanContent.Food... foods) {
        var meal = new MealPlanContent.Meal("LUNCH", "Pranzo", List.of(foods), null);
        return new MealPlanContent.Day(n, "Giorno " + n, false, 2000, 120, List.of(meal), null);
    }

    @Test
    void sumsChosenDaysConvertsCookedFoodsAndGroupsByAisle() {
        var content = new MealPlanContent("Menu", "", List.of(
            day(1, f("Petto di pollo", 300), f("Riso bianco (cotto)", 250), f("Uova intere", 120), f("Latte parzialmente scremato", 600)),
            day(2, f("Petto di pollo", 750), f("Riso bianco (crudo)", 80), f("Zucchine", 333), f("Olio extravergine d'oliva", 20)),
            day(3, f("Mandorle", 30), f("Fiocchi d'avena", 60))), List.of());

        var groups = service.build(content, List.of(1, 2));
        Map<String, Map<String, String>> byCat = groups.stream().collect(Collectors.toMap(ShoppingListService.Group::category,
            g -> g.items().stream().collect(Collectors.toMap(ShoppingListService.Item::name, ShoppingListService.Item::quantity))));

        // Ordine dei reparti come al supermercato; il giorno 3 non è compreso.
        assertEquals(List.of("Frutta e verdura", "Pane, pasta e cereali", "Carne e pesce", "Latticini e uova", "Condimenti e dispensa"),
            groups.stream().map(ShoppingListService.Group::category).toList());
        assertEquals("1,1 kg", byCat.get("Carne e pesce").get("Petto di pollo"));
        // 250 g di riso cotto = 100 g crudi, sommati agli 80 g crudi.
        assertEquals("180 g", byCat.get("Pane, pasta e cereali").get("Riso bianco (crudo)"));
        assertEquals("3 uova", byCat.get("Latticini e uova").get("Uova intere"));
        assertEquals("600 ml", byCat.get("Latticini e uova").get("Latte parzialmente scremato"));
        assertEquals("340 g", byCat.get("Frutta e verdura").get("Zucchine"));
        assertEquals("20 g", byCat.get("Condimenti e dispensa").get("Olio extravergine d'oliva"));
    }

    @Test
    void categoriesAndQuantities() {
        assertEquals("Legumi, tofu e frutta secca", service.category("Mandorle"));
        assertEquals("Legumi, tofu e frutta secca", service.category("Ceci in scatola (sgocciolati)"));
        assertEquals("Legumi, tofu e frutta secca", service.category("Tofu"));
        assertEquals("Condimenti e dispensa", service.category("Burro"));
        assertEquals("Condimenti e dispensa", service.category("Crema spalmabile alle nocciole"));
        assertEquals("Condimenti e dispensa", service.category("Proteine in polvere (whey)"));
        assertEquals("Bevande", service.category("Succo d'arancia"));
        assertEquals("Pane, pasta e cereali", service.category("Pane integrale"));
        assertEquals("Altro", service.category("Alimento sconosciuto"));
        assertEquals("1,5 l", ShoppingListService.quantity("Latte intero", 1450));
        assertEquals("2 kg", ShoppingListService.quantity("Patate", 1950));
        assertEquals("1 uovo", ShoppingListService.quantity("Uova intere", 40));
    }
}
