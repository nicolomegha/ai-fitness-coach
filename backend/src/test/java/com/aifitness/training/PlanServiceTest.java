package com.aifitness.training;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import com.aifitness.chat.DailyQuota;
import com.aifitness.fitness.FitnessProfile;
import com.aifitness.fitness.FitnessProfileRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

class PlanServiceTest {

    private static final UUID USER = UUID.randomUUID();

    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final WorkoutRepository workouts = mock(WorkoutRepository.class);
    private final FitnessProfileRepository profiles = mock(FitnessProfileRepository.class);
    private final AiPlanGenerator ai = mock(AiPlanGenerator.class);
    private final RulePlanGenerator rules = new RulePlanGenerator(new ExerciseCatalog());
    private final PlanService service = new PlanService(plans, workouts, profiles, rules, ai, new ObjectMapper(),
        Clock.fixed(Instant.parse("2026-11-27T10:00:00Z"), ZoneOffset.UTC), 2, "openai/gpt-oss-120b");

    private FitnessProfile profile(int days) {
        FitnessProfile p = new FitnessProfile(new User("a@example.test", "hash"));
        p.setHeightCm(175);
        p.setWeightKg(new BigDecimal("70"));
        p.setBirthDate(LocalDate.of(1996, 1, 1));
        p.setFitnessGoal("MUSCLE_GAIN");
        p.setExperienceLevel("BEGINNER");
        p.setTrainingDaysPerWeek(days);
        p.setSex("FEMALE");
        p.setActivityLevel("LIGHT");
        return p;
    }

    @BeforeEach
    void setUp() {
        when(workouts.findWithSets(any(), any(), any())).thenReturn(List.of());
        when(plans.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void withoutGroqKeyUsesTheRuleBasedPlan() {
        when(profiles.findByUser_Id(USER)).thenReturn(Optional.of(profile(3)));
        when(ai.generate(any())).thenThrow(new ChatModel.NotConfiguredException());

        service.generate(USER);

        ArgumentCaptor<TrainingPlan> saved = ArgumentCaptor.forClass(TrainingPlan.class);
        verify(plans).save(saved.capture());
        assertEquals("RULES", saved.getValue().getSource());
        assertEquals(PlanService.RULES_MODEL, saved.getValue().getModel());
        // Il ripiego sulle regole non consuma la quota AI: altre due generazioni sono ancora possibili.
        service.generate(USER);
        service.generate(USER);
        verify(plans, times(3)).save(any());
    }

    @Test
    void aiPlanIsSavedWithItsModelAndPassesProfileData() {
        when(profiles.findByUser_Id(USER)).thenReturn(Optional.of(profile(2)));
        when(ai.generate(any())).thenReturn(rules.generate(new RulePlanGenerator.Input(2, "MUSCLE_GAIN", "BEGINNER")));

        service.generate(USER);

        ArgumentCaptor<AiPlanGenerator.Input> input = ArgumentCaptor.forClass(AiPlanGenerator.Input.class);
        verify(ai).generate(input.capture());
        assertEquals(2, input.getValue().days());
        assertEquals(30, input.getValue().age());
        assertEquals("FEMALE", input.getValue().sex());
        ArgumentCaptor<TrainingPlan> saved = ArgumentCaptor.forClass(TrainingPlan.class);
        verify(plans).save(saved.capture());
        assertEquals("AI", saved.getValue().getSource());
        assertEquals("openai/gpt-oss-120b", saved.getValue().getModel());
    }

    @Test
    void aiFailuresFallBackToRulesWithoutConsumingQuota() {
        when(profiles.findByUser_Id(USER)).thenReturn(Optional.of(profile(2)));
        when(ai.generate(any())).thenThrow(new ChatModel.UnavailableException("down", null));

        for (int i = 0; i < 3; i++) service.generate(USER);
        ArgumentCaptor<TrainingPlan> saved = ArgumentCaptor.forClass(TrainingPlan.class);
        verify(plans, org.mockito.Mockito.times(3)).save(saved.capture());
        assertEquals("RULES", saved.getValue().getSource());

        // La quota non è stata consumata: alla risposta valida l'AI torna disponibile.
        org.mockito.Mockito.reset(ai);
        when(ai.generate(any())).thenReturn(rules.generate(new RulePlanGenerator.Input(2, "MUSCLE_GAIN", "BEGINNER")));
        service.generate(USER);
        verify(plans, org.mockito.Mockito.times(4)).save(saved.capture());
        assertEquals("AI", saved.getValue().getSource());
    }

    @Test
    void dailyLimitStopsAiGeneration() {
        when(profiles.findByUser_Id(USER)).thenReturn(Optional.of(profile(2)));
        when(ai.generate(any())).thenReturn(rules.generate(new RulePlanGenerator.Input(2, "MUSCLE_GAIN", "BEGINNER")));

        service.generate(USER);
        service.generate(USER);
        service.generate(USER); // oltre il limite: piano a regole, senza chiamare l'AI
        verify(ai, org.mockito.Mockito.times(2)).generate(any());
        ArgumentCaptor<TrainingPlan> saved = ArgumentCaptor.forClass(TrainingPlan.class);
        verify(plans, org.mockito.Mockito.times(3)).save(saved.capture());
        assertEquals("RULES", saved.getValue().getSource());
    }

    @Test
    void needsProfileWithTrainingDays() {
        when(profiles.findByUser_Id(USER)).thenReturn(Optional.empty());
        assertThrows(PlanService.ProfileRequiredException.class, () -> service.generate(USER));

        when(profiles.findByUser_Id(USER)).thenReturn(Optional.of(profile(0)));
        assertThrows(PlanService.NoTrainingDaysException.class, () -> service.generate(USER));
    }
}
