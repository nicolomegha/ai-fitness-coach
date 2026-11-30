package com.aifitness.nutrition;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.chat.ChatModel;
import com.aifitness.chat.DailyQuota;
import com.aifitness.fitness.FitnessProfile;
import com.aifitness.fitness.FitnessProfileRepository;
import com.aifitness.nutrition.NutritionDtos.EntryResponse;
import com.aifitness.targets.TargetCalculator;
import com.aifitness.targets.TargetsService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Menu settimanale: generazione (AI se disponibile, altrimenti a regole) e aggiunta di un pasto al diario. */
@Service
public class MealPlanService {

    private static final Logger log = LoggerFactory.getLogger(MealPlanService.class);
    static final String RULES_MODEL = "rules-v1";

    private final MealPlanRepository plans;
    private final FoodEntryRepository entries;
    private final FitnessProfileRepository profiles;
    private final TargetsService targets;
    private final RuleMealPlanner rules;
    private final AiMealPlanner ai;
    private final ObjectMapper json;
    private final Clock clock;
    private DailyQuota quota;

    /** Contatori nel database (in esecuzione); senza, restano in memoria come nei test unitari. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setUsageStore(com.aifitness.usage.UsageStore store) {
        this.quota = new DailyQuota(quota.limit(), "MEAL_PLAN", store);
    }
    private final String aiModel;

    public MealPlanService(MealPlanRepository plans, FoodEntryRepository entries, FitnessProfileRepository profiles,
                           TargetsService targets, RuleMealPlanner rules, AiMealPlanner ai, ObjectMapper json, Clock clock,
                           @Value("${app.nutrition.plan-daily-limit-per-user:3}") int dailyLimit,
                           @Value("${app.chat.model:openai/gpt-oss-120b}") String aiModel) {
        this.plans = plans;
        this.entries = entries;
        this.profiles = profiles;
        this.targets = targets;
        this.rules = rules;
        this.ai = ai;
        this.json = json;
        this.clock = clock;
        this.quota = new DailyQuota(dailyLimit);
        this.aiModel = aiModel;
    }

    public record PlanResponse(UUID id, Instant createdAt, String source, String model, MealPlanContent content) {}

    /**
     * @param plan  {@code null} se non è mai stato generato
     * @param today giorno della settimana di oggi (1 = lunedì), per aprire il menu sul giorno giusto
     */
    public record PlanState(PlanResponse plan, int today) {}

    public record ApplyRequest(UUID planId, int day, int meal, LocalDate eatenOn) {}

    private LocalDate today() {
        return LocalDate.now(clock.withZone(NutritionService.ZONE));
    }

    @Transactional(readOnly = true)
    public PlanState state(UUID userId) {
        return new PlanState(plans.findFirstByUserIdOrderByCreatedAtDesc(userId).map(this::toResponse).orElse(null),
            today().getDayOfWeek().getValue());
    }

    /** Nuovo menu. Non transazionale: la chiamata all'AI può durare decine di secondi. */
    public PlanState generate(UUID userId) {
        FitnessProfile p = profiles.findByUser_Id(userId).orElseThrow(ProfileRequiredException::new);
        TargetCalculator.Targets t = targets.findTargets(userId).orElseThrow(ProfileIncompleteException::new);
        DietRules.Input in = new DietRules.Input(p.getDietType(), p.getExcludedFoods(), p.getMealsPerDay(),
            p.getTrainingDaysPerWeek(), p.getFitnessGoal(), t.calories(), t.proteinG());

        Instant now = clock.instant();
        MealPlanContent content;
        String source;
        String model;
        boolean reserved = false;
        try {
            quota.reserve(userId, now);
            reserved = true;
            content = ai.generate(in);
            source = "AI";
            model = aiModel;
        } catch (ChatModel.NotConfiguredException | ChatModel.UnavailableException | ChatModel.RateLimitedException
                 | DailyQuota.LimitReachedException e) {
            // Senza chiave, con l'AI in errore o con il limite di oggi raggiunto si usa il menu a regole:
            // l'utente riceve comunque un menu valido, subito.
            if (reserved) quota.release(userId, now);
            if (!(e instanceof ChatModel.NotConfiguredException)) {
                log.warn("Meal plan: AI not used ({}), falling back to rules", e.getClass().getSimpleName());
            }
            content = rules.generate(in, ThreadLocalRandom.current().nextInt(1000));
            source = "RULES";
            model = RULES_MODEL;
        }

        try {
            plans.save(new MealPlan(userId, now, source, model, json.writeValueAsString(content)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialise meal plan", e);
        }
        log.info("Meal plan generated (source={})", source);
        return state(userId);
    }

    /** Aggiunge al diario gli alimenti di un pasto del menu, già con grammi e valori. */
    @Transactional
    public List<EntryResponse> apply(UUID userId, ApplyRequest r) {
        if (r.eatenOn() == null || r.eatenOn().isAfter(today().plusDays(1))) throw new NutritionService.FutureDateException();
        MealPlan plan = plans.findFirstByUserIdOrderByCreatedAtDesc(userId)
            .filter(x -> r.planId() == null || x.getId().equals(r.planId()))
            .orElseThrow(PlanNotFoundException::new);
        MealPlanContent content = toResponse(plan).content();
        if (r.day() < 1 || r.day() > content.days().size()) throw new PlanNotFoundException();
        List<MealPlanContent.Meal> meals = content.days().get(r.day() - 1).meals();
        if (r.meal() < 0 || r.meal() >= meals.size()) throw new PlanNotFoundException();

        MealPlanContent.Meal meal = meals.get(r.meal());
        return meal.items().stream()
            .map(f -> new FoodEntry(userId, new FoodEntryRequest(r.eatenOn(), meal.meal(), f.name(), null, one(f.grams()),
                one(f.kcal()), one(f.proteinG()), one(f.carbsG()), one(f.fatG()), one(f.fiberG()), "BASE", null)))
            .map(entries::save)
            .map(EntryResponse::from)
            .toList();
    }

    private static BigDecimal one(double v) {
        return BigDecimal.valueOf(v).setScale(1, RoundingMode.HALF_UP);
    }

    private PlanResponse toResponse(MealPlan p) {
        try {
            return new PlanResponse(p.getId(), p.getCreatedAt(), p.getSource(), p.getModel(),
                json.readValue(p.getContent(), MealPlanContent.class));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Corrupted meal plan " + p.getId(), e);
        }
    }

    public static class ProfileRequiredException extends RuntimeException {
        public ProfileRequiredException() {
            super("Fitness profile required");
        }
    }

    public static class ProfileIncompleteException extends RuntimeException {
        public ProfileIncompleteException() {
            super("Fitness profile incomplete");
        }
    }

    public static class PlanNotFoundException extends RuntimeException {
        public PlanNotFoundException() {
            super("Meal plan or meal not found");
        }
    }
}
