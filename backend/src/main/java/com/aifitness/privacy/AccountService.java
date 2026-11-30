package com.aifitness.privacy;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.auth.User;
import com.aifitness.auth.UserRepository;
import com.aifitness.coach.CoachAdviceRepository;
import com.aifitness.fitness.FitnessProfileRepository;
import com.aifitness.fitness.FitnessProfileResponse;
import com.aifitness.measurements.BodyMeasurementRepository;
import com.aifitness.measurements.MeasurementResponse;
import com.aifitness.nutrition.FoodEntryRepository;
import com.aifitness.nutrition.MealPlanRepository;
import com.aifitness.nutrition.NutritionDtos.EntryResponse;
import com.aifitness.training.TrainingPlanRepository;
import com.aifitness.training.TrainingService;
import com.aifitness.training.WorkoutRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Diritti dell'utente sui propri dati (GDPR): esportazione completa in formato leggibile da una macchina
 * (portabilità, art. 20) e cancellazione dell'account con tutti i dati (art. 17).
 */
@Service
public class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final FitnessProfileRepository profiles;
    private final BodyMeasurementRepository measurements;
    private final FoodEntryRepository food;
    private final WorkoutRepository workouts;
    private final TrainingPlanRepository trainingPlans;
    private final MealPlanRepository mealPlans;
    private final CoachAdviceRepository advices;
    private final ConsentRepository consents;
    private final ConsentService consentService;
    private final ObjectMapper json;
    private final Clock clock;

    public AccountService(UserRepository users, PasswordEncoder encoder, FitnessProfileRepository profiles,
                          BodyMeasurementRepository measurements, FoodEntryRepository food, WorkoutRepository workouts,
                          TrainingPlanRepository trainingPlans, MealPlanRepository mealPlans, CoachAdviceRepository advices,
                          ConsentRepository consents, ConsentService consentService, ObjectMapper json, Clock clock) {
        this.users = users;
        this.encoder = encoder;
        this.profiles = profiles;
        this.measurements = measurements;
        this.food = food;
        this.workouts = workouts;
        this.trainingPlans = trainingPlans;
        this.mealPlans = mealPlans;
        this.advices = advices;
        this.consents = consents;
        this.consentService = consentService;
        this.json = json;
        this.clock = clock;
    }

    /** Tutti i dati dell'utente conservati dall'app. */
    @Transactional(readOnly = true)
    public Map<String, Object> export(UUID userId) {
        User user = users.findById(userId).orElseThrow(UserNotFoundException::new);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("exportedAt", clock.instant());
        out.put("privacyPolicyVersion", consentService.policyVersion());
        out.put("note", "Esportazione completa dei dati conservati da FormaAI. Le conversazioni con la chat del coach "
            + "non sono salvate sul server e quindi non compaiono qui.");
        out.put("account", Map.of("id", user.id, "email", user.email));
        out.put("profile", profiles.findByUser_Id(userId).map(FitnessProfileResponse::from).orElse(null));
        out.put("measurements", measurements.findByUserIdOrderByMeasuredAtAsc(userId).stream().map(MeasurementResponse::from).toList());
        out.put("foodDiary", food.findByUserIdOrderByEatenOnAscCreatedAtAsc(userId).stream().map(EntryResponse::from).toList());
        out.put("workouts", workouts.findWithSets(userId, LocalDate.of(2000, 1, 1), LocalDate.of(2100, 1, 1)).stream()
            .map(TrainingService::toResponse).toList());
        out.put("trainingPlans", trainingPlans.findByUserIdOrderByCreatedAtAsc(userId).stream()
            .map(p -> stored(p.getCreatedAt(), p.getSource(), p.getModel(), p.getContent())).toList());
        out.put("mealPlans", mealPlans.findByUserIdOrderByCreatedAtAsc(userId).stream()
            .map(p -> stored(p.getCreatedAt(), p.getSource(), p.getModel(), p.getContent())).toList());
        out.put("coachAdvice", advices.findByUserIdOrderByCreatedAtAsc(userId).stream()
            .map(a -> stored(a.getCreatedAt(), null, a.getModel(), a.getContent())).toList());
        out.put("consents", consents.findByUserIdOrderByCreatedAtAsc(userId).stream()
            .map(c -> Map.of("type", c.getType(), "granted", c.isGranted(), "policyVersion", c.getPolicyVersion(),
                "createdAt", c.getCreatedAt()))
            .toList());
        return out;
    }

    /**
     * Elimina l'account e, a cascata nel database, tutti i dati collegati (profilo, misure, diario, allenamenti,
     * piani, consigli, consensi). Richiede la password: un token rubato da solo non basta.
     */
    @Transactional
    public void delete(UUID userId, String password) {
        User user = users.findById(userId).orElseThrow(UserNotFoundException::new);
        if (password == null || !encoder.matches(password, user.passwordHash)) throw new WrongPasswordException();
        users.delete(user);
        users.flush();
        log.info("Account deleted on user request");
    }

    private Map<String, Object> stored(Object createdAt, String source, String model, String content) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("createdAt", createdAt);
        if (source != null) m.put("source", source);
        m.put("model", model);
        m.put("content", parse(content));
        return m;
    }

    private JsonNode parse(String content) {
        try {
            return json.readTree(content);
        } catch (JsonProcessingException e) {
            return json.getNodeFactory().textNode(content);
        }
    }

    public static class WrongPasswordException extends RuntimeException {
        public WrongPasswordException() {
            super("Wrong password");
        }
    }

    public static class UserNotFoundException extends RuntimeException {
        public UserNotFoundException() {
            super("User not found");
        }
    }

    /** Elenco delle chiavi dell'esportazione, nell'ordine in cui compaiono. */
    static final List<String> SECTIONS = List.of("exportedAt", "privacyPolicyVersion", "note", "account", "profile",
        "measurements", "foodDiary", "workouts", "trainingPlans", "mealPlans", "coachAdvice", "consents");
}
