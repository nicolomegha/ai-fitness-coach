package com.aifitness.nutrition;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.aifitness.chat.ChatModel;
import com.aifitness.chat.DailyQuota;
import com.aifitness.nutrition.NutritionDtos.EntryResponse;

/** Menu settimanale consigliato dell'utente autenticato. */
@RestController
@RequestMapping("/api/v1/nutrition/plan")
public class MealPlanController {

    private static final Logger log = LoggerFactory.getLogger(MealPlanController.class);

    private final MealPlanService service;
    private final MealPlanEditor editor;
    private final ShoppingListService shopping;

    public MealPlanController(MealPlanService service, MealPlanEditor editor, ShoppingListService shopping) {
        this.service = service;
        this.editor = editor;
        this.shopping = shopping;
    }

    /** Lista della spesa del menu attivo; {@code days} (1 = lunedì) per limitarla ad alcuni giorni. */
    @GetMapping("/shopping-list")
    public ShoppingListService.ShoppingList shoppingList(@AuthenticationPrincipal Jwt jwt,
                                                         @RequestParam(required = false) List<Integer> days) {
        return shopping.build(userId(jwt), days);
    }

    @GetMapping
    public MealPlanService.PlanState plan(@AuthenticationPrincipal Jwt jwt) {
        return service.state(userId(jwt));
    }

    @PostMapping
    public ResponseEntity<MealPlanService.PlanState> generate(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.generate(userId(jwt)));
    }

    /** Aggiunge al diario del giorno {@code eatenOn} gli alimenti del pasto {@code meal} (indice) del giorno {@code day}. */
    @PostMapping("/apply")
    public ResponseEntity<List<EntryResponse>> apply(@AuthenticationPrincipal Jwt jwt,
                                                     @RequestBody MealPlanService.ApplyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.apply(userId(jwt), request));
    }

    /** Alternative per l'alimento {@code item} del pasto {@code meal} (indici) del giorno {@code day}. */
    @GetMapping("/alternatives")
    public List<MealPlanEditor.Alternative> alternatives(@AuthenticationPrincipal Jwt jwt, @RequestParam int day,
                                                         @RequestParam int meal, @RequestParam int item) {
        return editor.alternatives(userId(jwt), day, meal, item);
    }

    /** Sostituisce un alimento nel pasto, nel giorno o in tutta la settimana; restituisce il menu aggiornato. */
    @PostMapping("/swap")
    public MealPlanService.PlanState swap(@AuthenticationPrincipal Jwt jwt, @RequestBody MealPlanEditor.SwapRequest request) {
        UUID user = userId(jwt);
        editor.swap(user, request);
        return service.state(user);
    }

    @ExceptionHandler(MealPlanEditor.InvalidSwapException.class)
    ResponseEntity<Map<String, Object>> invalidSwap() {
        return ResponseEntity.badRequest().body(Map.of("error", "INVALID_SWAP"));
    }

    @ExceptionHandler(MealPlanEditor.FoodNotInPlanException.class)
    ResponseEntity<Map<String, Object>> foodNotInPlan() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "FOOD_NOT_IN_PLAN"));
    }

    @ExceptionHandler(MealPlanService.ProfileRequiredException.class)
    ResponseEntity<Map<String, Object>> profileRequired() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "PROFILE_REQUIRED"));
    }

    @ExceptionHandler(MealPlanService.ProfileIncompleteException.class)
    ResponseEntity<Map<String, Object>> profileIncomplete() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "PROFILE_INCOMPLETE"));
    }

    @ExceptionHandler(MealPlanService.PlanNotFoundException.class)
    ResponseEntity<Map<String, Object>> notFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "PLAN_NOT_FOUND"));
    }

    @ExceptionHandler(NutritionService.FutureDateException.class)
    ResponseEntity<Map<String, Object>> futureDate() {
        return ResponseEntity.badRequest().body(Map.of("error", "FUTURE_DATE"));
    }

    @ExceptionHandler(DailyQuota.LimitReachedException.class)
    ResponseEntity<Map<String, Object>> dailyLimit(DailyQuota.LimitReachedException e) {
        return tooMany("MEAL_PLAN_DAILY_LIMIT", e.retryAfterSeconds());
    }

    @ExceptionHandler(ChatModel.RateLimitedException.class)
    ResponseEntity<Map<String, Object>> rateLimited(ChatModel.RateLimitedException e) {
        return tooMany("AI_RATE_LIMITED", e.retryAfterSeconds());
    }

    @ExceptionHandler(ChatModel.UnavailableException.class)
    ResponseEntity<Map<String, Object>> unavailable(ChatModel.UnavailableException e) {
        log.warn("Meal plan generation unavailable: {}", e.getMessage(), e.getCause());
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", "AI_UNAVAILABLE"));
    }

    private static ResponseEntity<Map<String, Object>> tooMany(String code, long retryAfterSeconds) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
            .header(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds))
            .body(Map.of("error", code, "retryAfterSeconds", retryAfterSeconds));
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
