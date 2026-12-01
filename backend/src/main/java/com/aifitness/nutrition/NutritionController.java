package com.aifitness.nutrition;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.aifitness.chat.ChatModel;
import com.aifitness.chat.DailyQuota;
import com.aifitness.nutrition.NutritionDtos.DayResponse;
import com.aifitness.nutrition.NutritionDtos.EntryResponse;
import com.aifitness.nutrition.NutritionDtos.EstimateResponse;
import com.aifitness.nutrition.NutritionDtos.HistoryResponse;
import com.aifitness.nutrition.NutritionDtos.SearchResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Diario alimentare dell'utente autenticato. */
@RestController
@RequestMapping("/api/v1/nutrition")
public class NutritionController {

    private static final Logger log = LoggerFactory.getLogger(NutritionController.class);
    private static final Pattern BARCODE = Pattern.compile("\\d{4,14}");

    private final NutritionService service;
    private final MealEstimateService estimates;

    public NutritionController(NutritionService service, MealEstimateService estimates) {
        this.service = service;
        this.estimates = estimates;
    }

    public record EstimateRequest(@NotBlank @Size(min = 3, max = 500) String description) {}

    /** @param image JPEG in base64 (anche con il prefisso "data:image/jpeg;base64,"), al massimo circa 2 MB */
    public record PhotoEstimateRequest(@NotBlank @Size(max = MAX_PHOTO_BASE64) String image, @Size(max = 300) String note) {}

    static final int MAX_PHOTO_BASE64 = 2_800_000;

    /** Pasti di un giorno con totali e obiettivi; senza {@code date} è oggi (fuso di Roma). */
    @GetMapping("/day")
    public DayResponse day(@AuthenticationPrincipal Jwt jwt,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return service.day(userId(jwt), date == null ? service.today() : date);
    }

    @GetMapping("/history")
    public ResponseEntity<HistoryResponse> history(@AuthenticationPrincipal Jwt jwt,
                                                   @RequestParam(defaultValue = "7") int days) {
        if (days < 7 || days > 90) return ResponseEntity.badRequest().build();
        return ResponseEntity.ok(service.history(userId(jwt), days));
    }

    @PostMapping("/entries")
    public ResponseEntity<EntryResponse> add(@AuthenticationPrincipal Jwt jwt,
                                             @Valid @RequestBody FoodEntryRequest request) {
        EntryResponse created = service.add(userId(jwt), request);
        return ResponseEntity.created(URI.create("/api/v1/nutrition/entries/" + created.id())).body(created);
    }

    @DeleteMapping("/entries/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.delete(userId(jwt), id) ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @GetMapping("/foods/search")
    public ResponseEntity<SearchResponse> search(@AuthenticationPrincipal Jwt jwt, @RequestParam String q) {
        String query = q.trim();
        if (query.length() < 2 || query.length() > 60) return ResponseEntity.badRequest().build();
        return ResponseEntity.ok(service.search(userId(jwt), query));
    }

    @GetMapping("/foods/recent")
    public List<FoodItem> recent(@AuthenticationPrincipal Jwt jwt) {
        return service.recentFoods(userId(jwt));
    }

    /** Valori per 100 g di un prodotto Open Food Facts. */
    @GetMapping("/foods/products/{code}")
    public ResponseEntity<FoodItem> product(@PathVariable String code) {
        if (!BARCODE.matcher(code).matches()) return ResponseEntity.badRequest().build();
        return ResponseEntity.of(service.product(code));
    }

    @PostMapping("/estimate")
    public EstimateResponse estimate(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody EstimateRequest request) {
        return estimates.estimate(userId(jwt), request.description());
    }

    /** Stima dalla foto del piatto: la foto va a Groq (con il consenso AI) e non viene salvata. */
    @PostMapping("/estimate/photo")
    public EstimateResponse estimatePhoto(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PhotoEstimateRequest request) {
        return estimates.estimatePhoto(userId(jwt), jpegBase64(request.image()), request.note());
    }

    /** Toglie l'eventuale prefisso e controlla che sia davvero un JPEG. */
    static String jpegBase64(String image) {
        String b64 = image.trim();
        int comma = b64.indexOf(',');
        if (b64.startsWith("data:")) {
            if (comma < 0 || !b64.substring(0, comma).equals("data:image/jpeg;base64")) throw new InvalidImageException();
            b64 = b64.substring(comma + 1);
        }
        byte[] bytes;
        try {
            bytes = java.util.Base64.getDecoder().decode(b64);
        } catch (IllegalArgumentException e) {
            throw new InvalidImageException();
        }
        if (bytes.length < 100 || (bytes[0] & 0xff) != 0xFF || (bytes[1] & 0xff) != 0xD8 || (bytes[2] & 0xff) != 0xFF) {
            throw new InvalidImageException();
        }
        return b64;
    }

    static class InvalidImageException extends RuntimeException {
        InvalidImageException() {
            super("Invalid image");
        }
    }

    @ExceptionHandler(InvalidImageException.class)
    ResponseEntity<Map<String, Object>> invalidImage() {
        return ResponseEntity.badRequest().body(Map.of("error", "INVALID_IMAGE"));
    }

    // Errori con un codice leggibile dal frontend (server.error.include-message=never nasconde i messaggi).

    @ExceptionHandler(NutritionService.FutureDateException.class)
    ResponseEntity<Map<String, Object>> futureDate() {
        return ResponseEntity.badRequest().body(Map.of("error", "FUTURE_DATE"));
    }

    @ExceptionHandler(OpenFoodFactsClient.UnavailableException.class)
    ResponseEntity<Map<String, Object>> foodsUnavailable(OpenFoodFactsClient.UnavailableException e) {
        log.warn("Open Food Facts unavailable: {}", e.getCause() == null ? e.getMessage() : e.getCause().getMessage());
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", "FOODS_UNAVAILABLE"));
    }

    @ExceptionHandler(ChatModel.ConsentRequiredException.class)
    ResponseEntity<Map<String, Object>> aiConsentRequired() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "AI_CONSENT_REQUIRED"));
    }

    @ExceptionHandler(ChatModel.NotConfiguredException.class)
    ResponseEntity<Map<String, Object>> aiNotConfigured() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", "AI_NOT_CONFIGURED"));
    }

    @ExceptionHandler(DailyQuota.LimitReachedException.class)
    ResponseEntity<Map<String, Object>> dailyLimit(DailyQuota.LimitReachedException e) {
        return tooMany("ESTIMATE_DAILY_LIMIT", e.retryAfterSeconds());
    }

    @ExceptionHandler(ChatModel.RateLimitedException.class)
    ResponseEntity<Map<String, Object>> rateLimited(ChatModel.RateLimitedException e) {
        return tooMany("AI_RATE_LIMITED", e.retryAfterSeconds());
    }

    @ExceptionHandler(ChatModel.UnavailableException.class)
    ResponseEntity<Map<String, Object>> aiUnavailable(ChatModel.UnavailableException e) {
        log.warn("Meal estimate unavailable: {}", e.getMessage(), e.getCause());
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
