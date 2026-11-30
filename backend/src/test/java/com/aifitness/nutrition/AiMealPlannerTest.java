package com.aifitness.nutrition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.aifitness.chat.ChatModel;
import com.fasterxml.jackson.databind.ObjectMapper;

class AiMealPlannerTest {

    private final BaseFoodCatalog catalog = new BaseFoodCatalog();
    private final ChatModel model = mock(ChatModel.class);
    private final AiMealPlanner planner = new AiMealPlanner(model, catalog, new ObjectMapper());
    private final DietRules.Input vegetarian = new DietRules.Input("VEGETARIAN", List.of("GLUTEN"), 3, 3, "MAINTENANCE", 2000, 110);

    /** 7 giorni uguali: colazione, pranzo (con un alimento vietato e uno inventato), cena. */
    private static String week(String lunchExtra) {
        String day = """
            {"day":%d,"meals":[
              {"meal":"BREAKFAST","items":[{"food":"yogurt greco 0%% grassi","grams":250},{"food":"Banana","grams":150},{"food":"Gallette di riso","grams":40}]},
              {"meal":"LUNCH","items":[{"food":"Riso basmati (crudo)","grams":100},{"food":"Ceci in scatola (sgocciolati)","grams":200},
                {"food":"Zucchine","grams":200},{"food":"Olio extravergine d'oliva","grams":15}%s]},
              {"meal":"DINNER","items":[{"food":"Uova intere","grams":120},{"food":"Patate","grams":350},{"food":"Spinaci","grams":200},{"food":"Olio extravergine d'oliva","grams":10}]}
            ]}""";
        StringBuilder sb = new StringBuilder("{\"title\":\"Menu verde\",\"summary\":\"Sette giorni.\",\"tips\":[\"Bevi acqua\"],\"days\":[");
        for (int d = 1; d <= 7; d++) sb.append(d > 1 ? "," : "").append(String.format(day, d, lunchExtra));
        return sb.append("]}").toString();
    }

    @Test
    void keepsOnlyAllowedFoodsAndScalesPortionsToTheDailyTarget() {
        when(model.replyJson(eq(AiMealPlanner.SYSTEM_PROMPT), anyString(), eq(AiMealPlanner.MAX_TOKENS)))
            .thenReturn(week(",{\"food\":\"Petto di pollo\",\"grams\":120},{\"food\":\"Pane comune\",\"grams\":50},{\"food\":\"Seitan\",\"grams\":100}"));

        MealPlanContent plan = planner.generate(vegetarian);

        assertEquals("Menu verde", plan.title());
        assertEquals(7, plan.days().size());
        MealPlanContent.Day monday = plan.days().get(0);
        List<String> lunch = monday.meals().get(1).items().stream().map(MealPlanContent.Food::name).toList();
        // Pollo (vegetariano), pane (glutine) e seitan (non in elenco) scartati.
        assertEquals(List.of("Riso basmati (crudo)", "Ceci in scatola (sgocciolati)", "Zucchine", "Olio extravergine d'oliva"), lunch);
        // Nome normalizzato all'elenco ("yogurt greco 0% grassi" -> "Yogurt greco 0% grassi").
        assertEquals("Yogurt greco 0% grassi", monday.meals().get(0).items().get(0).name());
        assertEquals("BREAKFAST", monday.meals().get(0).meal());
        assertEquals("Colazione", monday.meals().get(0).name());
        // Porzioni riscalate: calorie del giorno vicine all'obiettivo, valori calcolati dal backend.
        assertTrue(Math.abs(monday.totals().kcal() - monday.targetKcal()) / monday.targetKcal() < 0.05,
            monday.totals().kcal() + " su " + monday.targetKcal());
        assertTrue(monday.meals().stream().flatMap(m -> m.items().stream()).allMatch(f -> f.grams() % 5 == 0));
    }

    @Test
    void mealsWithoutCarbsGetASideAndEveryDayReachesItsTarget() {
        // Come visto dal vivo: pranzo e cena solo con proteina e verdura, porzioni piccole.
        String lean = week("").replace("{\"food\":\"Riso basmati (crudo)\",\"grams\":100},", "")
            .replace("{\"food\":\"Patate\",\"grams\":350},", "");
        when(model.replyJson(anyString(), anyString(), eq(AiMealPlanner.MAX_TOKENS))).thenReturn(lean);

        MealPlanContent plan = planner.generate(vegetarian);

        for (MealPlanContent.Day day : plan.days()) {
            assertTrue(Math.abs(day.totals().kcal() - day.targetKcal()) / day.targetKcal() < 0.1,
                day.label() + ": " + day.totals().kcal() + " su " + day.targetKcal());
            List<String> lunch = day.meals().get(1).items().stream().map(MealPlanContent.Food::name).toList();
            assertTrue(lunch.stream().anyMatch(n -> List.of("Patate", "Gallette di riso", "Riso basmati (crudo)",
                "Quinoa (cruda)", "Avocado").contains(n)), "contorno mancante: " + lunch);
        }
    }

    @Test
    void wrongStructureIsRejected() {
        assertThrows(ChatModel.UnavailableException.class, () -> planner.parse("non json", vegetarian,
            DietRules.allowedFoods(catalog, vegetarian)));
        assertThrows(ChatModel.UnavailableException.class, () -> planner.parse("{\"days\":[]}", vegetarian,
            DietRules.allowedFoods(catalog, vegetarian)));
        // Un pasto con solo alimenti non ammessi resta vuoto: piano rifiutato.
        String onlyMeat = week("").replace(
            "{\"food\":\"Uova intere\",\"grams\":120},{\"food\":\"Patate\",\"grams\":350},{\"food\":\"Spinaci\",\"grams\":200},{\"food\":\"Olio extravergine d'oliva\",\"grams\":10}",
            "{\"food\":\"Petto di pollo\",\"grams\":120},{\"food\":\"Bresaola\",\"grams\":50}");
        org.junit.jupiter.api.Assertions.assertTrue(onlyMeat.contains("Bresaola"));
        assertThrows(ChatModel.UnavailableException.class, () -> planner.parse(onlyMeat, vegetarian,
            DietRules.allowedFoods(catalog, vegetarian)));
    }

    @Test
    void promptListsOnlyAllowedFoodsAndDailyTargets() {
        String prompt = planner.prompt(vegetarian, DietRules.allowedFoods(catalog, vegetarian));
        assertTrue(prompt.contains("Dieta: vegetariana; esclusi: GLUTEN"));
        assertTrue(prompt.contains("- 1 Lunedì: 2150 kcal, 110 g proteine, giorno di allenamento"), prompt);
        assertTrue(prompt.contains("BREAKFAST | Colazione | 25%"));
        assertTrue(prompt.contains("Tofu | 120 | 13 | 1.5 | 7"));
        assertFalse(prompt.contains("Petto di pollo"));
        assertFalse(prompt.contains("Pasta di semola"));
        assertFalse(prompt.contains("@"));
    }
}
