package com.aifitness.coach;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.aifitness.fitness.FitnessProfile;
import com.aifitness.fitness.FitnessProfileRepository;
import com.aifitness.measurements.BodyMeasurement;
import com.aifitness.measurements.BodyMeasurementRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class CoachService {

    /** Periodo di misurazioni passato al coach. */
    static final Duration HISTORY = Duration.ofDays(90);
    private static final ZoneId ZONE = ZoneId.of("Europe/Rome");

    private final CoachClient coach;
    /** Aggiunge diario alimentare e allenamenti ai dati del coach. */
    private final CoachEnricher enricher;
    private final CoachAdviceRepository advices;
    private final FitnessProfileRepository profiles;
    private final BodyMeasurementRepository measurements;
    private final ObjectMapper json;
    private final Clock clock;
    private final Duration cooldown;

    /** Utenti con una generazione in corso: evita richieste doppie in parallelo. */
    private final Set<UUID> inFlight = ConcurrentHashMap.newKeySet();

    public CoachService(
            CoachClient coach,
            CoachAdviceRepository advices,
            FitnessProfileRepository profiles,
            BodyMeasurementRepository measurements,
            ObjectMapper json,
            Clock clock,
            long cooldownMinutes
    ) {
        this(coach, advices, profiles, measurements, CoachEnricher.NONE, json, clock, cooldownMinutes);
    }

    @Autowired
    public CoachService(
            CoachClient coach,
            CoachAdviceRepository advices,
            FitnessProfileRepository profiles,
            BodyMeasurementRepository measurements,
            CoachEnricher enricher,
            ObjectMapper json,
            Clock clock,
            @Value("${app.coach.cooldown-minutes:10}") long cooldownMinutes
    ) {
        this.enricher = enricher;
        this.coach = coach;
        this.advices = advices;
        this.profiles = profiles;
        this.measurements = measurements;
        this.json = json;
        this.clock = clock;
        this.cooldown = Duration.ofMinutes(cooldownMinutes);
    }

    public Optional<CoachAdviceResponse> latest(UUID userId) {
        return advices.findFirstByUserIdOrderByCreatedAtDesc(userId).map(this::toResponse);
    }

    /**
     * Genera un nuovo consiglio. Non è transazionale di proposito: con il coach AI la chiamata
     * dura secondi e non deve tenere aperta una transazione sul database.
     */
    public CoachAdviceResponse generate(UUID userId) {
        Instant now = clock.instant();
        if (coach.hasCost()) {
            advices.findFirstByUserIdOrderByCreatedAtDesc(userId).ifPresent(last -> {
                Instant next = last.getCreatedAt().plus(cooldown);
                if (now.isBefore(next)) {
                    throw new CooldownException(Duration.between(now, next).toSeconds() + 1);
                }
            });
        }

        FitnessProfile profile = profiles.findByUser_Id(userId).orElseThrow(ProfileRequiredException::new);

        if (!inFlight.add(userId)) {
            throw new CooldownException(30);
        }
        try {
            List<BodyMeasurement> recent = measurements
                .findByUserIdAndMeasuredAtGreaterThanEqualOrderByMeasuredAtAsc(userId, now.minus(HISTORY));
            CoachClient.Result result = coach.generate(enricher.enrich(input(profile, recent, now), userId));

            CoachAdviceEntity saved = advices.saveAndFlush(
                new CoachAdviceEntity(userId, now, result.model(), json.writeValueAsString(result.advice())));
            return toResponse(saved);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize coach advice", e);
        } finally {
            inFlight.remove(userId);
        }
    }

    public static CoachInput input(FitnessProfile p, List<BodyMeasurement> chronological, Instant now) {
        LocalDate today = LocalDate.ofInstant(now, ZONE);
        return new CoachInput(
            today,
            Period.between(p.getBirthDate(), today).getYears(),
            p.getHeightCm(),
            p.getWeightKg(),
            p.getFitnessGoal(),
            p.getExperienceLevel(),
            p.getTrainingDaysPerWeek(),
            chronological.stream()
                .map(m -> new CoachInput.Point(
                    LocalDate.ofInstant(m.getMeasuredAt(), ZONE),
                    m.getWeightKg(), m.getWaistCm(), m.getHipCm(), m.getChestCm()))
                .toList());
    }

    private CoachAdviceResponse toResponse(CoachAdviceEntity e) {
        boolean rules = e.getModel().startsWith("rules");
        try {
            return new CoachAdviceResponse(
                e.getId(),
                e.getCreatedAt(),
                e.getModel(),
                rules ? "RULES" : "AI",
                json.readValue(e.getContent(), CoachAdvice.class),
                coach.hasCost() ? e.getCreatedAt().plus(cooldown) : e.getCreatedAt());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Corrupted coach advice " + e.getId(), ex);
        }
    }

    public static class ProfileRequiredException extends RuntimeException {
        public ProfileRequiredException() {
            super("Fitness profile required");
        }
    }

    public static class CooldownException extends RuntimeException {
        private final long retryAfterSeconds;

        public CooldownException(long retryAfterSeconds) {
            super("Coach cooldown");
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public long retryAfterSeconds() {
            return retryAfterSeconds;
        }
    }
}
