package com.aifitness.coach;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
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

import com.aifitness.auth.User;
import com.aifitness.fitness.FitnessProfile;
import com.aifitness.fitness.FitnessProfileRepository;
import com.aifitness.measurements.BodyMeasurement;
import com.aifitness.measurements.BodyMeasurementRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

@ExtendWith(MockitoExtension.class)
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
    }

    @Test
    void generatesAndStoresAdvice() {
        when(advices.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.empty());
        when(profiles.findByUser_Id(userId)).thenReturn(Optional.of(profile()));
        when(measurements.findByUserIdAndMeasuredAtGreaterThanEqualOrderByMeasuredAtAsc(userId, NOW.minus(Duration.ofDays(90))))
            .thenReturn(List.of());
        when(coach.generate(anyString())).thenReturn(new CoachClient.Result(ADVICE, "claude-opus-5-5"));
        when(advices.saveAndFlush(any(CoachAdviceEntity.class))).thenAnswer(i -> i.getArgument(0));

        CoachAdviceResponse response = service.generate(userId);

        assertEquals("Stai andando bene.", response.advice().summary());
        assertEquals("claude-opus-5-5", response.model());
        assertEquals(NOW.plus(Duration.ofMinutes(10)), response.nextAvailableAt());

        ArgumentCaptor<CoachAdviceEntity> saved = ArgumentCaptor.forClass(CoachAdviceEntity.class);
        verify(advices).saveAndFlush(saved.capture());
        assertEquals(userId, saved.getValue().getUserId());
        assertTrue(saved.getValue().getContent().contains("Più passi"));
    }

    @Test
    void enforcesCooldownWithoutCallingTheModel() {
        CoachAdviceEntity recent = new CoachAdviceEntity(userId, NOW.minus(Duration.ofMinutes(3)), "m", "{}");
        when(advices.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(recent));

        CoachService.CooldownException ex = assertThrows(CoachService.CooldownException.class, () -> service.generate(userId));

        assertEquals(7 * 60 + 1, ex.retryAfterSeconds());
        verifyNoInteractions(coach);
    }

    @Test
    void allowsNewAdviceAfterCooldown() {
        CoachAdviceEntity old = new CoachAdviceEntity(userId, NOW.minus(Duration.ofMinutes(11)), "m", "{}");
        when(advices.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(old));
        when(profiles.findByUser_Id(userId)).thenReturn(Optional.of(profile()));
        when(coach.generate(anyString())).thenReturn(new CoachClient.Result(ADVICE, "claude-opus-5-5"));
        when(advices.saveAndFlush(any(CoachAdviceEntity.class))).thenAnswer(i -> i.getArgument(0));

        service.generate(userId);

        verify(coach).generate(anyString());
    }

    @Test
    void requiresProfile() {
        when(advices.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.empty());
        when(profiles.findByUser_Id(userId)).thenReturn(Optional.empty());

        assertThrows(CoachService.ProfileRequiredException.class, () -> service.generate(userId));
        verifyNoInteractions(coach);
    }

    @Test
    void doesNotStoreAnythingWhenTheModelFails() {
        when(advices.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.empty());
        when(profiles.findByUser_Id(userId)).thenReturn(Optional.of(profile()));
        when(coach.generate(anyString())).thenThrow(new CoachClient.UnavailableException("boom", null));

        assertThrows(CoachClient.UnavailableException.class, () -> service.generate(userId));
        verify(advices, never()).saveAndFlush(any());

        // Il blocco "in corso" viene rilasciato: un nuovo tentativo arriva di nuovo al modello.
        assertThrows(CoachClient.UnavailableException.class, () -> service.generate(userId));
    }

    @Test
    void describesProfileAndMeasurementsAsPlainData() {
        String text = service.describe(profile(), List.of(
            new BodyMeasurement(userId, Instant.parse("2026-11-01T07:30:00Z"), new BigDecimal("80.00"), new BigDecimal("90.0"), null, null),
            new BodyMeasurement(userId, Instant.parse("2026-11-26T07:30:00Z"), new BigDecimal("78.40"), null, null, null)
        ), NOW);

        assertTrue(text.contains("Data di oggi: 2026-11-27"), text);
        assertTrue(text.contains("età: 31 anni"), text);
        assertTrue(text.contains("obiettivo: perdere peso"), text);
        assertTrue(text.contains("esperienza: intermedio"), text);
        assertTrue(text.contains("2026-11-01 | 80 | 90 | - | -"), text);
        assertTrue(text.contains("2026-11-26 | 78.4 | - | - | -"), text);
    }

    @Test
    void saysWhenThereAreNoMeasurements() {
        assertTrue(service.describe(profile(), List.of(), NOW).contains("nessuna"));
    }

    @Test
    void latestReadsStoredAdvice() throws Exception {
        CoachAdviceEntity stored = new CoachAdviceEntity(userId, NOW, "claude-opus-5-5", json.writeValueAsString(ADVICE));
        when(advices.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(stored));

        CoachAdviceResponse latest = service.latest(userId).orElseThrow();

        assertEquals("Più passi", latest.advice().suggestions().get(0).title());
    }

    private static FitnessProfile profile() {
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
