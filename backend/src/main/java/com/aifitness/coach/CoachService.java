package com.aifitness.coach;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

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

    /** Periodo di misurazioni inviato al coach. */
    static final Duration HISTORY = Duration.ofDays(90);
    /** Tetto alle righe inviate, per tenere la richiesta piccola anche con molte misurazioni. */
    static final int MAX_ROWS = 120;
    private static final ZoneId ZONE = ZoneId.of("Europe/Rome");

    private static final Map<String, String> GOALS = Map.of(
        "WEIGHT_LOSS", "perdere peso",
        "MAINTENANCE", "mantenersi",
        "MUSCLE_GAIN", "aumentare massa muscolare");
    private static final Map<String, String> LEVELS = Map.of(
        "BEGINNER", "principiante",
        "INTERMEDIATE", "intermedio",
        "ADVANCED", "avanzato");

    private final CoachClient coach;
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
            @Value("${app.coach.cooldown-minutes:10}") long cooldownMinutes
    ) {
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
     * Genera un nuovo consiglio. Non è transazionale di proposito: la chiamata al modello dura
     * secondi e non deve tenere aperta una transazione sul database.
     */
    public CoachAdviceResponse generate(UUID userId) {
        Instant now = clock.instant();
        advices.findFirstByUserIdOrderByCreatedAtDesc(userId).ifPresent(last -> {
            Instant next = last.getCreatedAt().plus(cooldown);
            if (now.isBefore(next)) {
                throw new CooldownException(Duration.between(now, next).toSeconds() + 1);
            }
        });

        FitnessProfile profile = profiles.findByUser_Id(userId).orElseThrow(ProfileRequiredException::new);

        if (!inFlight.add(userId)) {
            throw new CooldownException(30);
        }
        try {
            List<BodyMeasurement> recent = measurements
                .findByUserIdAndMeasuredAtGreaterThanEqualOrderByMeasuredAtAsc(userId, now.minus(HISTORY));
            CoachClient.Result result = coach.generate(describe(profile, recent, now));

            CoachAdviceEntity saved = advices.saveAndFlush(
                new CoachAdviceEntity(userId, now, result.model(), json.writeValueAsString(result.advice())));
            return toResponse(saved);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize coach advice", e);
        } finally {
            inFlight.remove(userId);
        }
    }

    /** Riepilogo dei dati in testo semplice: contiene solo numeri, date e valori ammessi (nessun testo libero). */
    String describe(FitnessProfile p, List<BodyMeasurement> chronological, Instant now) {
        LocalDate today = LocalDate.ofInstant(now, ZONE);
        StringBuilder sb = new StringBuilder();
        sb.append("Data di oggi: ").append(today).append("\n\n");
        sb.append("Profilo:\n");
        sb.append("- età: ").append(Period.between(p.getBirthDate(), today).getYears()).append(" anni\n");
        sb.append("- altezza: ").append(p.getHeightCm()).append(" cm\n");
        sb.append("- peso attuale: ").append(fmt(p.getWeightKg())).append(" kg\n");
        sb.append("- obiettivo: ").append(GOALS.getOrDefault(p.getFitnessGoal(), p.getFitnessGoal())).append("\n");
        sb.append("- esperienza: ").append(LEVELS.getOrDefault(p.getExperienceLevel(), p.getExperienceLevel())).append("\n");
        sb.append("- allenamenti a settimana: ").append(p.getTrainingDaysPerWeek()).append("\n\n");

        List<BodyMeasurement> rows = chronological.size() > MAX_ROWS
            ? chronological.subList(chronological.size() - MAX_ROWS, chronological.size())
            : chronological;
        sb.append("Misurazioni degli ultimi ").append(HISTORY.toDays()).append(" giorni (")
            .append(rows.size()).append(", dalla più vecchia; '-' = non misurato):\n");
        if (rows.isEmpty()) {
            sb.append("nessuna\n");
        }
        sb.append(rows.isEmpty() ? "" : "data | peso kg | vita cm | fianchi cm | petto cm\n");
        for (BodyMeasurement m : rows) {
            sb.append(LocalDate.ofInstant(m.getMeasuredAt(), ZONE)).append(" | ")
                .append(fmt(m.getWeightKg())).append(" | ")
                .append(fmt(m.getWaistCm())).append(" | ")
                .append(fmt(m.getHipCm())).append(" | ")
                .append(fmt(m.getChestCm())).append("\n");
        }
        return sb.toString();
    }

    private static String fmt(BigDecimal value) {
        return value == null ? "-" : value.stripTrailingZeros().toPlainString();
    }

    private CoachAdviceResponse toResponse(CoachAdviceEntity e) {
        try {
            return new CoachAdviceResponse(
                e.getId(),
                e.getCreatedAt(),
                e.getModel(),
                json.readValue(e.getContent(), CoachAdvice.class),
                e.getCreatedAt().plus(cooldown));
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
