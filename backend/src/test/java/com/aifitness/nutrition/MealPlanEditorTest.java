package com.aifitness.nutrition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.aifitness.auth.User;
import com.aifitness.chat.ChatMessage;
import com.aifitness.chat.ChatModel;
import com.aifitness.chat.MenuAssistant;
import com.aifitness.fitness.FitnessProfile;
import com.aifitness.fitness.FitnessProfileRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

class MealPlanEditorTest {

    private static final UUID USER = UUID.randomUUID();
    private final BaseFoodCatalog catalog = new BaseFoodCatalog();
    private final MealPlanRepository plans = mock(MealPlanRepository.class);
    private final FitnessProfileRepository profiles = mock(FitnessProfileRepository.class);
    private final ChatModel model = mock(ChatModel.class);
    private final ObjectMapper json = new ObjectMapper();
    // Lunedì 30 novembre 2026.
    private final MealPlanEditor editor = new MealPlanEditor(plans, profiles, catalog, model, json,
        Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneOffset.UTC));

    private MealPlan plan;
    private MealPlanContent content;

    private FoodItem item(String name) {
        return catalog.find(name).orElseThrow();
    }

    private MealPlanContent.Meal meal(String code, String name, Object... foodsAndGrams) {
        List<MealPlanContent.Food> items = new java.util.ArrayList<>();
        for (int i = 0; i < foodsAndGrams.length; i += 2) {
            items.add(MealPlanContent.food(item((String) foodsAndGrams[i]), ((Number) foodsAndGrams[i + 1]).doubleValue()));
        }
        return new MealPlanContent.Meal(code, name, items, MealPlanContent.Nutrients.sum(items));
    }

    @BeforeEach
    void setUp() throws Exception {
        List<MealPlanContent.Day> days = new java.util.ArrayList<>();
        for (int d = 1; d <= 7; d++) {
            List<MealPlanContent.Meal> meals = List.of(
                meal("BREAKFAST", "Colazione", "Fiocchi d'avena", 60, "Yogurt greco 0% grassi", 170, "Banana", 120),
                meal("LUNCH", "Pranzo", "Pasta di semola (cruda)", 90, "Salmone fresco", 150, "Zucchine", 200),
                meal("DINNER", "Cena", d == 2 ? "Petto di pollo" : "Salmone fresco", 150, "Patate", 250, "Spinaci", 200));
            days.add(new MealPlanContent.Day(d, DietRules.DAY_LABELS.get(d - 1), d % 2 == 1, 2000, 120, meals,
                MealPlanContent.Nutrients.sumMeals(meals)));
        }
        content = new MealPlanContent("Menu", "", days, List.of());
        plan = new MealPlan(USER, Instant.parse("2026-11-30T08:00:00Z"), "RULES", "rules-v1", json.writeValueAsString(content));
        when(plans.findFirstByUserIdOrderByCreatedAtDesc(USER)).thenReturn(Optional.of(plan));
        when(plans.save(any())).thenAnswer(i -> i.getArgument(0));

        FitnessProfile p = new FitnessProfile(new User("a@example.test", "hash"));
        p.setHeightCm(175);
        p.setWeightKg(new BigDecimal("70"));
        p.setBirthDate(LocalDate.of(1996, 1, 1));
        p.setFitnessGoal("MAINTENANCE");
        p.setExperienceLevel("BEGINNER");
        p.setTrainingDaysPerWeek(3);
        p.setDietType("OMNIVORE");
        p.setExcludedFoods(List.of("LACTOSE"));
        when(profiles.findByUser_Id(USER)).thenReturn(Optional.of(p));
    }

    @Test
    void replacementKeepsTheCaloriesOfTheOriginal() {
        MealPlanContent.Food salmon = MealPlanContent.food(item("Salmone fresco"), 150); // 277,5 kcal
        MealPlanContent.Food chicken = MealPlanEditor.replacement(item("Petto di pollo"), salmon);
        assertEquals(250, chicken.grams()); // 277,5 / 1,10 ≈ 252 -> 250 g
        assertTrue(Math.abs(chicken.kcal() - salmon.kcal()) < 10);
    }

    @Test
    void swapScopesMealDayOrWholeWeek() {
        FoodItem chicken = item("Petto di pollo");

        MealPlanContent oneMeal = MealPlanEditor.apply(content, new MealPlanEditor.SwapRequest(null, "Salmone fresco", "Petto di pollo", 1, "LUNCH"), chicken);
        assertEquals("Petto di pollo", oneMeal.days().get(0).meals().get(1).items().get(1).name());
        assertEquals("Salmone fresco", oneMeal.days().get(0).meals().get(2).items().get(0).name()); // cena invariata
        assertEquals("Salmone fresco", oneMeal.days().get(2).meals().get(1).items().get(1).name()); // altri giorni invariati

        MealPlanContent week = MealPlanEditor.apply(content, new MealPlanEditor.SwapRequest(null, "salmone FRESCO", "Petto di pollo", 0, null), chicken);
        assertFalse(json.valueToTree(week).toString().contains("Salmone fresco"));
        // Martedì la cena ha già il pollo: lì non si duplica, il pranzo invece cambia.
        assertEquals("Petto di pollo", week.days().get(1).meals().get(1).items().get(1).name());
        // I totali si ricalcolano.
        assertTrue(week.days().get(0).totals().proteinG() > content.days().get(0).totals().proteinG());

        assertSame(content, MealPlanEditor.apply(content, new MealPlanEditor.SwapRequest(null, "Tofu", "Petto di pollo", 0, null), chicken));
    }

    @Test
    void swapRejectsFoodsOutsideTheDietAndSavesValidChanges() {
        // Lattosio escluso: la mozzarella non è un sostituto ammesso.
        assertThrows(MealPlanEditor.InvalidSwapException.class,
            () -> editor.swap(USER, new MealPlanEditor.SwapRequest(null, "Salmone fresco", "Mozzarella", 1, "LUNCH")));
        assertThrows(MealPlanEditor.InvalidSwapException.class,
            () -> editor.swap(USER, new MealPlanEditor.SwapRequest(null, "Salmone fresco", "Seitan", 1, "LUNCH")));
        assertThrows(MealPlanEditor.FoodNotInPlanException.class,
            () -> editor.swap(USER, new MealPlanEditor.SwapRequest(null, "Tofu", "Petto di pollo", 1, null)));
        verify(plans, never()).save(any());

        MealPlanService.PlanResponse r = editor.swap(USER, new MealPlanEditor.SwapRequest(null, "Banana", "Mela", 0, "BREAKFAST"));
        assertTrue(r.content().days().stream().allMatch(d -> d.meals().get(0).items().get(2).name().equals("Mela")));
        verify(plans).save(plan);
    }

    @Test
    void alternativesAreOfTheSameKindAndAllowed() {
        List<MealPlanEditor.Alternative> alts = editor.alternatives(USER, 1, 1, 1); // salmone del pranzo di lunedì
        assertFalse(alts.isEmpty());
        assertTrue(alts.size() <= MealPlanEditor.MAX_ALTERNATIVES);
        List<String> names = alts.stream().map(MealPlanEditor.Alternative::name).toList();
        assertTrue(names.contains("Petto di pollo") || names.contains("Merluzzo"), names.toString());
        assertFalse(names.contains("Mozzarella")); // lattosio escluso
        assertFalse(names.contains("Pasta di semola (cruda)")); // non è una proteina
        assertFalse(names.contains("Salmone fresco"));
        alts.forEach(a -> assertTrue(Math.abs(a.kcal() - 277.5) < 0.45 * 277.5, a.toString()));
    }

    @Test
    void onlyMessagesAskingToChangeTheMenuCallTheModel() {
        assertTrue(MealPlanEditor.looksLikeMenuEdit("Puoi sostituire il salmone a cena?"));
        assertTrue(MealPlanEditor.looksLikeMenuEdit("Non mi piace lo yogurt della colazione"));
        assertFalse(MealPlanEditor.looksLikeMenuEdit("Quante proteine devo mangiare?"));
        assertFalse(MealPlanEditor.looksLikeMenuEdit("Sostituisci la panca con le flessioni"));

        assertTrue(editor.propose(USER, List.of(new ChatMessage("user", "Come sto andando?"))).isEmpty());
        verify(model, never()).replyJson(anyString(), anyString());
    }

    @Test
    void proposalKeepsOnlyValidChanges() {
        when(model.replyJson(eq(MealPlanEditor.EXTRACT_PROMPT), anyString())).thenReturn("""
            {"reply":"Ti propongo il pollo al posto del salmone.","changes":[
              {"day":0,"meal":"ALL","from":"Salmone fresco","to":"Petto di pollo"},
              {"day":1,"meal":"BREAKFAST","from":"Yogurt greco 0% grassi","to":"Mozzarella"},
              {"day":3,"meal":"LUNCH","from":"Tofu","to":"Petto di pollo"},
              {"day":9,"meal":"LUNCH","from":"Salmone fresco","to":"Merluzzo"}]}
            """);

        MenuAssistant.Proposal p = editor.propose(USER, List.of(new ChatMessage("user", "Niente salmone nel menu, mettimi il pollo"))).orElseThrow();

        assertEquals("Ti propongo il pollo al posto del salmone.", p.reply());
        assertEquals(1, p.changes().size()); // latticino escluso, tofu assente, giorno 9 non valido
        MenuAssistant.Change c = p.changes().get(0);
        assertEquals("Salmone fresco", c.from());
        assertEquals("Petto di pollo", c.to());
        assertEquals("tutta la settimana", c.where());
        assertEquals(13, c.occurrences()); // 7 pranzi + 6 cene (martedì la cena ha già il pollo)
        assertEquals(250, c.grams());
    }

    @Test
    void todayMenuDescribesTodaysMeals() {
        String today = editor.todayMenu(USER).orElseThrow();
        assertTrue(today.startsWith("Lunedì (allenamento)"), today);
        assertTrue(today.contains("LUNCH (Pranzo): Pasta di semola (cruda) 90 g, Salmone fresco 150 g, Zucchine 200 g"), today);
    }
}
