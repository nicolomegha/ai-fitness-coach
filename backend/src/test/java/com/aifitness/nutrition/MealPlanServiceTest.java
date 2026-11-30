package com.aifitness.nutrition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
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
import org.mockito.ArgumentCaptor;

import com.aifitness.auth.User;
import com.aifitness.chat.ChatModel;
import com.aifitness.fitness.FitnessProfile;
import com.aifitness.fitness.FitnessProfileRepository;
import com.aifitness.targets.TargetCalculator;
import com.aifitness.targets.TargetsService;
import com.fasterxml.jackson.databind.ObjectMapper;

class MealPlanServiceTest {

    private static final UUID USER = UUID.randomUUID();

    private final MealPlanRepository plans = mock(MealPlanRepository.class);
    private final FoodEntryRepository entries = mock(FoodEntryRepository.class);
    private final FitnessProfileRepository profiles = mock(FitnessProfileRepository.class);
    private final TargetsService targets = mock(TargetsService.class);
    private final AiMealPlanner ai = mock(AiMealPlanner.class);
    private final RuleMealPlanner rules = new RuleMealPlanner(new BaseFoodCatalog());
    private final MealPlanService service = new MealPlanService(plans, entries, profiles, targets, rules, ai, new ObjectMapper(),
        Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), ZoneOffset.UTC), 2, "openai/gpt-oss-120b");

    @BeforeEach
    void setUp() {
        FitnessProfile p = new FitnessProfile(new User("a@example.test", "hash"));
        p.setHeightCm(175);
        p.setWeightKg(new BigDecimal("70"));
        p.setBirthDate(LocalDate.of(1996, 1, 1));
        p.setFitnessGoal("MAINTENANCE");
        p.setExperienceLevel("BEGINNER");
        p.setTrainingDaysPerWeek(3);
        p.setSex("FEMALE");
        p.setActivityLevel("LIGHT");
        p.setDietType("VEGETARIAN");
        p.setExcludedFoods(List.of("GLUTEN"));
        p.setMealsPerDay(4);
        when(profiles.findByUser_Id(USER)).thenReturn(Optional.of(p));
        TargetCalculator.Targets t = mock(TargetCalculator.Targets.class);
        when(t.calories()).thenReturn(2000);
        when(t.proteinG()).thenReturn(110);
        when(targets.findTargets(USER)).thenReturn(Optional.of(t));
        when(plans.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private MealPlan saved() {
        ArgumentCaptor<MealPlan> c = ArgumentCaptor.forClass(MealPlan.class);
        verify(plans, org.mockito.Mockito.atLeastOnce()).save(c.capture());
        return c.getValue();
    }

    @Test
    void aiMenuIsSavedWithProfilePreferences() {
        when(ai.generate(any())).thenReturn(rules.generate(new DietRules.Input("VEGETARIAN", List.of("GLUTEN"), 4, 3, "MAINTENANCE", 2000, 110), 1));
        service.generate(USER);

        ArgumentCaptor<DietRules.Input> in = ArgumentCaptor.forClass(DietRules.Input.class);
        verify(ai).generate(in.capture());
        assertEquals(new DietRules.Input("VEGETARIAN", List.of("GLUTEN"), 4, 3, "MAINTENANCE", 2000, 110), in.getValue());
        assertEquals("AI", saved().getSource());
    }

    @Test
    void aiFailuresFallBackToTheRuleBasedMenu() {
        when(ai.generate(any())).thenThrow(new ChatModel.UnavailableException("rifiuto", null));
        service.generate(USER);
        assertEquals("RULES", saved().getSource());
        assertEquals(MealPlanService.RULES_MODEL, saved().getModel());
    }

    @Test
    void afterTheDailyLimitTheRuleBasedMenuIsUsed() {
        when(ai.generate(any())).thenReturn(rules.generate(new DietRules.Input("VEGETARIAN", List.of(), 4, 3, "MAINTENANCE", 2000, 110), 1));
        service.generate(USER);
        service.generate(USER);
        service.generate(USER); // limite di 2: il terzo è a regole
        verify(ai, times(2)).generate(any());
        assertEquals("RULES", saved().getSource());
    }

    @Test
    void needsACompleteProfile() {
        when(targets.findTargets(USER)).thenReturn(Optional.empty());
        assertThrows(MealPlanService.ProfileIncompleteException.class, () -> service.generate(USER));
        when(profiles.findByUser_Id(USER)).thenReturn(Optional.empty());
        assertThrows(MealPlanService.ProfileRequiredException.class, () -> service.generate(USER));
    }
}
