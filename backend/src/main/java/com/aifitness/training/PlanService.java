package com.aifitness.training;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.chat.ChatModel;
import com.aifitness.chat.DailyQuota;
import com.aifitness.fitness.FitnessProfile;
import com.aifitness.fitness.FitnessProfileRepository;
import com.aifitness.training.TrainingDtos.PlanResponse;
import com.aifitness.training.TrainingDtos.PlanState;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Piano settimanale: generazione (AI se disponibile, altrimenti a regole) e avanzamento della settimana. */
@Service
public class PlanService {

    private static final Logger log = LoggerFactory.getLogger(PlanService.class);
    static final String RULES_MODEL = "rules-v1";

    private final TrainingPlanRepository plans;
    private final TrainingPreferencesService preferences;
    private final WorkoutRepository workouts;
    private final FitnessProfileRepository profiles;
    private final RulePlanGenerator rules;
    private final AiPlanGenerator ai;
    private final ObjectMapper json;
    private final Clock clock;
    private DailyQuota quota;

    /** Contatori nel database (in esecuzione); senza, restano in memoria come nei test unitari. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setUsageStore(com.aifitness.usage.UsageStore store) {
        this.quota = new DailyQuota(quota.limit(), "TRAINING_PLAN", store);
    }
    private final String aiModel;

    /** Senza preferenze salvate: solo palestra con i giorni del profilo (test). */
    public PlanService(TrainingPlanRepository plans, WorkoutRepository workouts, FitnessProfileRepository profiles,
                       RulePlanGenerator rules, AiPlanGenerator ai, ObjectMapper json, Clock clock, int dailyLimit,
                       String aiModel) {
        this(plans, workouts, profiles, null, rules, ai, json, clock, dailyLimit, aiModel);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PlanService(TrainingPlanRepository plans, WorkoutRepository workouts, FitnessProfileRepository profiles,
                       TrainingPreferencesService preferences, RulePlanGenerator rules, AiPlanGenerator ai,
                       ObjectMapper json, Clock clock,
                       @Value("${app.training.plan-daily-limit-per-user:5}") int dailyLimit,
                       @Value("${app.chat.model:openai/gpt-oss-120b}") String aiModel) {
        this.preferences = preferences;
        this.plans = plans;
        this.workouts = workouts;
        this.profiles = profiles;
        this.rules = rules;
        this.ai = ai;
        this.json = json;
        this.clock = clock;
        this.quota = new DailyQuota(dailyLimit);
        this.aiModel = aiModel;
    }

    @Transactional(readOnly = true)
    public PlanState state(UUID userId) {
        LocalDate today = LocalDate.now(clock.withZone(TrainingService.ZONE));
        LocalDate start = TrainingService.weekStart(today);
        LocalDate end = start.plusDays(6);
        List<Workout> week = workouts.findWithSets(userId, start, end);
        TrainingPlan plan = plans.findFirstByUserIdOrderByCreatedAtDesc(userId).orElse(null);
        List<Integer> done = plan == null ? List.of() : week.stream()
            .filter(w -> plan.getId().equals(w.getPlanId()) && w.getPlanDay() != null)
            .map(Workout::getPlanDay).distinct().sorted().toList();
        Integer target = profiles.findByUser_Id(userId).map(FitnessProfile::getTrainingDaysPerWeek).orElse(null);
        return new PlanState(plan == null ? null : toResponse(plan), start, end, week.size(), target, done);
    }

    /**
     * Nuovo piano. Con la chiave Groq lo prepara l'AI (limite giornaliero per utente), senza usa le regole.
     * Le transazioni sono brevi: la chiamata all'AI può durare decine di secondi.
     */
    public PlanState generate(UUID userId) {
        FitnessProfile profile = profiles.findByUser_Id(userId).orElseThrow(ProfileRequiredException::new);
        TrainingPreferencesService.Preferences prefs = preferences != null ? preferences.get(userId)
            : new TrainingPreferencesService.Preferences(
                List.of(new TrainingPreferencesService.Activity("GYM", Math.max(0, profile.getTrainingDaysPerWeek()))),
                null, List.of("GYM"), 60, false);
        if (prefs.totalDays() < 1) throw new NoTrainingDaysException();
        RulePlanGenerator.Input ruleInput = new RulePlanGenerator.Input(profile.getFitnessGoal(), profile.getExperienceLevel(),
            prefs.activities(), prefs.otherActivity(), prefs.equipmentSet(), prefs.sessionMinutes());

        Instant now = clock.instant();
        PlanContent content;
        String source;
        String model;
        boolean reserved = false;
        try {
            quota.reserve(userId, now);
            reserved = true;
            content = ai.generate(new AiPlanGenerator.Input(profile.getFitnessGoal(), profile.getExperienceLevel(),
                Period.between(profile.getBirthDate(), LocalDate.now(clock.withZone(TrainingService.ZONE))).getYears(),
                profile.getSex(), recentTraining(userId), prefs.activities(), prefs.otherActivity(), prefs.equipmentSet(),
                prefs.sessionMinutes()));
            source = "AI";
            model = aiModel;
        } catch (ChatModel.NotConfiguredException | ChatModel.UnavailableException | ChatModel.RateLimitedException
                 | DailyQuota.LimitReachedException e) {
            // Senza AI (chiave, consenso, limite o risposta non valida) il piano a regole è sempre disponibile.
            if (reserved) quota.release(userId, now);
            if (!(e instanceof ChatModel.NotConfiguredException)) log.warn("AI training plan not used: {}", e.getClass().getSimpleName());
            content = rules.generate(ruleInput);
            source = "RULES";
            model = RULES_MODEL;
        } catch (RuntimeException e) {
            if (reserved) quota.release(userId, now);
            throw e;
        }

        try {
            plans.save(new TrainingPlan(userId, now, source, model, json.writeValueAsString(content)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialise plan", e);
        }
        log.info("Training plan generated (source={}, sessions={})", source, content.sessions().size());
        return state(userId);
    }

    /** Riassunto degli ultimi 28 giorni per il prompt: un esercizio per riga, con il carico migliore. */
    List<String> recentTraining(UUID userId) {
        LocalDate today = LocalDate.now(clock.withZone(TrainingService.ZONE));
        List<Workout> recent = workouts.findWithSets(userId, today.minusDays(28), today);
        if (recent.isEmpty()) return List.of();

        record Acc(String name, BigDecimal bestKg, Integer bestReps) {}
        Map<String, Acc> byExercise = new LinkedHashMap<>();
        for (Workout w : recent) {
            for (WorkoutSet s : w.getSets()) {
                byExercise.merge(s.exerciseId(), new Acc(s.getExerciseName(), s.getWeightKg(), s.getReps()), (a, b) -> {
                    boolean heavier = b.bestKg() != null && (a.bestKg() == null || b.bestKg().compareTo(a.bestKg()) > 0);
                    boolean moreReps = a.bestKg() == null && b.bestKg() == null && b.bestReps() != null
                        && (a.bestReps() == null || b.bestReps() > a.bestReps());
                    return heavier || moreReps ? new Acc(a.name(), b.bestKg(), b.bestReps()) : a;
                });
            }
        }
        List<String> lines = new ArrayList<>();
        lines.add(recent.size() + " allenamenti");
        byExercise.values().stream()
            .sorted(Comparator.comparing(Acc::name))
            .limit(20)
            .forEach(a -> lines.add(a.name() + (a.bestKg() != null
                ? ": migliore " + a.bestKg().stripTrailingZeros().toPlainString() + " kg x " + a.bestReps()
                : a.bestReps() != null ? ": fino a " + a.bestReps() + " ripetizioni" : "")));
        return lines;
    }

    private PlanResponse toResponse(TrainingPlan p) {
        try {
            return new PlanResponse(p.getId(), p.getCreatedAt(), p.getSource(), p.getModel(),
                json.readValue(p.getContent(), PlanContent.class));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Corrupted plan " + p.getId(), e);
        }
    }

    public static class ProfileRequiredException extends RuntimeException {
        public ProfileRequiredException() {
            super("Fitness profile required");
        }
    }

    public static class NoTrainingDaysException extends RuntimeException {
        public NoTrainingDaysException() {
            super("Profile has 0 training days per week");
        }
    }
}
