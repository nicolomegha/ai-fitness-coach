package com.aifitness.coach;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.aifitness.auth.User;
import com.aifitness.fitness.FitnessProfile;
import com.aifitness.fitness.FitnessProfileRepository;
import com.aifitness.measurements.BodyMeasurement;
import com.aifitness.measurements.BodyMeasurementRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CoachServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-27T10:00:00Z");

    private static final CoachAdvice ADVICE = new CoachAdvice(
        "Stai andando bene.",
        List.of("Il peso cala di circa 0,5 kg a settimana."),
        List.of(new CoachAdvice.Suggestion("Più passi", "Punta a 8.000 passi al giorno.")),
        "");

    @Mock private CoachClient coach;
    @Mock private CoachAdviceRepository advices;
    @Mock private FitnessProfileRepository profiles;
    @Mock private BodyMeasurementRepository measurements;

    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());
    private final UUID userId = UUID.randomUUID();
    private CoachService service;

    @BeforeEach
    void setUp() {
        service = new CoachService(coach, advices, profiles, measurements, json, Clock.fixed(NOW, ZoneOffset.UTC), 10);
        when(coach.hasCost()).thenReturn(true);
        when(advices.saveAndFlush(any(CoachAdviceEntity.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void generatesAndStoresAdvice() {
        when(advices.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.empty());
        when(profiles.findByUser_Id(userId)).thenReturn(Optional.of(profile()));
        when(measurements.findByUserIdAndMeasuredAtGreaterThanEqualOrderByMeasuredAtAsc(userId, NOW.minus(Duration.ofDays(90))))
            .thenReturn(List.of());
        when(coach.generate(any())).thenReturn(new CoachClient.Result(ADVICE, "claude-opus-5-5"));

        CoachAdviceResponse response = service.generate(userId);

        assertEquals("Stai andando bene.", response.advice().summary());
        assertEquals("AI", response.source());
        assertEquals(NOW.plus(Duration.ofMinutes(10)), response.nextAvailableAt());

        ArgumentCaptor<CoachAdviceEntity> saved = ArgumentCaptor.forClass(CoachAdviceEntity.class);
        verify(advices).saveAndFlush(saved.capture());
        assertEquals(userId, saved.getValue().getUserId());
        assertTrue(saved.getValue().getContent().contains("Più passi"));
    }

    @Test
    void enforcesCooldownForPaidCoachWithoutCallingIt() {
        CoachAdviceEntity recent = new CoachAdviceEntity(userId, NOW.minus(Duration.ofMinutes(3)), "claude-opus-5-5", "{}");
        when(advices.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(recent));

        CoachService.CooldownException ex = assertThrows(CoachService.CooldownException.class, () -> service.generate(userId));

        assertEquals(7 * 60 + 1, ex.retryAfterSeconds());
        verify(coach, never()).generate(any());
    }

    @Test
    void freeCoachHasNoCooldown() {
        when(coach.hasCost()).thenReturn(false);
        CoachAdviceEntity recent = new CoachAdviceEntity(userId, NOW.minus(Duration.ofMinutes(1)), "rules-v1", "{}");
        when(advices.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(recent));
        when(profiles.findByUser_Id(userId)).thenReturn(Optional.of(profile()));
        when(coach.generate(any())).thenReturn(new CoachClient.Result(ADVICE, "rules-v1"));

        CoachAdviceResponse response = service.generate(userId);

        assertEquals("RULES", response.source());
        assertEquals(NOW, response.nextAvailableAt());
    }

    @Test
    void requiresProfile() {
        when(advices.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.empty());
        when(profiles.findByUser_Id(userId)).thenReturn(Optional.empty());

        assertThrows(CoachService.ProfileRequiredException.class, () -> service.generate(userId));
        verify(coach, never()).generate(any());
    }

    @Test
    void doesNotStoreAnythingWhenTheModelFails() {
        when(advices.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.empty());
        when(profiles.findByUser_Id(userId)).thenReturn(Optional.of(profile()));
        when(coach.generate(any())).thenThrow(new CoachClient.UnavailableException("boom", null));

        assertThrows(CoachClient.UnavailableException.class, () -> service.generate(userId));
        verify(advices, never()).saveAndFlush(any());

        // Il blocco "in corso" viene rilasciato: un nuovo tentativo arriva di nuovo al coach.
        assertThrows(CoachClient.UnavailableException.class, () -> service.generate(userId));
    }

    @Test
    void buildsInputFromProfileAndMeasurements() {
        CoachInput in = CoachService.input(profile(), List.of(
            new BodyMeasurement(userId, Instant.parse("2026-11-01T07:30:00Z"), new BigDecimal("80.00"), new BigDecimal("90.0"), null, null)
        ), NOW);

        assertEquals(LocalDate.of(2026, 11, 27), in.today());
        assertEquals(31, in.age());
        assertEquals("WEIGHT_LOSS", in.goal());
        assertEquals(1, in.measurements().size());
        assertEquals(LocalDate.of(2026, 11, 1), in.measurements().get(0).date());
    }

    @Test
    void latestReadsStoredAdvice() throws Exception {
        CoachAdviceEntity stored = new CoachAdviceEntity(userId, NOW, "claude-opus-5-5", json.writeValueAsString(ADVICE));
        when(advices.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(stored));

        CoachAdviceResponse latest = service.latest(userId).orElseThrow();

        assertEquals("Più passi", latest.advice().suggestions().get(0).title());
        verifyNoInteractions(profiles);
    }

    static FitnessProfile profile() {
        FitnessProfile p = new FitnessProfile(new User("coach@example.test", "hash"));
        p.setHeightCm(180);
        p.setWeightKg(new BigDecimal("78.40"));
        p.setBirthDate(LocalDate.of(1995, 5, 10));
        p.setFitnessGoal("WEIGHT_LOSS");
        p.setExperienceLevel("INTERMEDIATE");
        p.setTrainingDaysPerWeek(3);
        return p;
    }
}
