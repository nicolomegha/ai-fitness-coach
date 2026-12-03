package com.aifitness.training;

import java.net.URI;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
import com.aifitness.chat.JpegImage;
import com.aifitness.training.TrainingDtos.PlanState;
import com.aifitness.training.TrainingDtos.ProgressResponse;
import com.aifitness.training.TrainingDtos.SummaryResponse;
import com.aifitness.training.TrainingDtos.UsedExercise;
import com.aifitness.training.TrainingDtos.WorkoutRequest;
import com.aifitness.training.TrainingDtos.WorkoutResponse;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Size;

/** Diario allenamenti e piano settimanale dell'utente autenticato. */
@RestController
@RequestMapping("/api/v1/training")
public class TrainingController {

    private static final Logger log = LoggerFactory.getLogger(TrainingController.class);
    static final int MAX_RANGE_DAYS = 366;

    private final TrainingService service;
    private final PlanService plans;
    private final ExerciseCatalog catalog;

    private final TrainingPreferencesService preferences;
    private final SessionPrepService prep;
    private final PlanImportService imports;

    public TrainingController(TrainingService service, PlanService plans, ExerciseCatalog catalog,
                              TrainingPreferencesService preferences, SessionPrepService prep,
                              PlanImportService imports) {
        this.imports = imports;
        this.preferences = preferences;
        this.prep = prep;
        this.service = service;
        this.plans = plans;
        this.catalog = catalog;
    }

    /** Catalogo esercizi; con {@code q} solo quelli che corrispondono. */
    @GetMapping("/exercises")
    public List<ExerciseCatalog.Exercise> exercises(@RequestParam(required = false) String q) {
        return q == null || q.isBlank() ? catalog.all() : catalog.search(q, 20);
    }

    /** Allenamenti dal più recente; default ultimi 30 giorni. */
    @GetMapping("/workouts")
    public ResponseEntity<List<WorkoutResponse>> workouts(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate end = to == null ? service.today() : to;
        LocalDate start = from == null ? end.minusDays(29) : from;
        if (start.isAfter(end) || ChronoUnit.DAYS.between(start, end) >= MAX_RANGE_DAYS) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(service.list(userId(jwt), start, end));
    }

    @PostMapping("/workouts")
    public ResponseEntity<WorkoutResponse> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody WorkoutRequest request) {
        WorkoutResponse created = service.create(userId(jwt), request);
        return ResponseEntity.created(URI.create("/api/v1/training/workouts/" + created.id())).body(created);
    }

    @DeleteMapping("/workouts/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.delete(userId(jwt), id) ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    @GetMapping("/summary")
    public ResponseEntity<SummaryResponse> summary(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "8") int weeks) {
        if (weeks < 1 || weeks > 52) return ResponseEntity.badRequest().build();
        return ResponseEntity.ok(service.summary(userId(jwt), weeks));
    }

    /** Esercizi registrati nell'ultimo anno, dal più recente. */
    @GetMapping("/exercises/used")
    public List<UsedExercise> used(@AuthenticationPrincipal Jwt jwt) {
        return service.usedExercises(userId(jwt));
    }

    /** Progressi di un esercizio: {@code id} è la chiave del catalogo o "custom:nome". */
    @GetMapping("/progress")
    public ProgressResponse progress(@AuthenticationPrincipal Jwt jwt, @RequestParam String exercise) {
        return service.progress(userId(jwt), exercise);
    }

    @GetMapping("/plan")
    public PlanState plan(@AuthenticationPrincipal Jwt jwt) {
        return plans.state(userId(jwt));
    }

    @PostMapping("/plan")
    public ResponseEntity<PlanState> generatePlan(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(plans.generate(userId(jwt)));
    }

    /** Sessione del piano pronta per la modalità allenamento: ultima volta e suggerimento per ogni esercizio. */
    @GetMapping("/plan/sessions/{day}")
    public SessionPrepService.SessionPrep session(@AuthenticationPrincipal Jwt jwt, @org.springframework.web.bind.annotation.PathVariable int day,
                                                  @RequestParam(required = false) UUID planId) {
        return prep.prepare(userId(jwt), planId, day);
    }

    /**
     * Legge con l'AI una scheda già pronta (foto JPEG o testo incollato) e restituisce la bozza da controllare.
     * Non salva nulla; la foto va a Groq (con il consenso AI) e non viene conservata.
     */
    @PostMapping("/plan/import/read")
    public PlanImportService.ReadResult readImport(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ImportReadRequest request) {
        String image = request.image() == null || request.image().isBlank() ? null : JpegImage.base64(request.image());
        return imports.read(userId(jwt), image, request.text());
    }

    /** Salva la scheda (controllata dall'utente o scritta a mano) come piano attivo. */
    @PostMapping("/plan/import")
    public ResponseEntity<PlanState> saveImport(@AuthenticationPrincipal Jwt jwt, @RequestBody PlanContent plan) {
        imports.save(userId(jwt), plan);
        return ResponseEntity.status(HttpStatus.CREATED).body(plans.state(userId(jwt)));
    }

    /** Foto della scheda (con una nota facoltativa) oppure il testo della scheda. */
    public record ImportReadRequest(@Size(max = JpegImage.MAX_BASE64) String image, @Size(max = 6000) String text) {
        @AssertTrue(message = "a photo or at least 10 characters of text")
        public boolean isPresent() {
            return (image != null && !image.isBlank()) || (text != null && text.trim().length() >= 10);
        }
    }

    @ExceptionHandler(PlanImportService.EmptyImportException.class)
    ResponseEntity<Map<String, Object>> emptyImport() {
        return ResponseEntity.unprocessableEntity().body(Map.of("error", "PLAN_IMPORT_EMPTY"));
    }

    @ExceptionHandler(PlanImportService.ImportLimitException.class)
    ResponseEntity<Map<String, Object>> importLimit(PlanImportService.ImportLimitException e) {
        return tooMany("IMPORT_DAILY_LIMIT", e.retryAfterSeconds());
    }

    @ExceptionHandler(JpegImage.InvalidImageException.class)
    ResponseEntity<Map<String, Object>> invalidImage() {
        return ResponseEntity.badRequest().body(Map.of("error", "INVALID_IMAGE"));
    }

    @ExceptionHandler(ChatModel.ConsentRequiredException.class)
    ResponseEntity<Map<String, Object>> aiConsentRequired() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "AI_CONSENT_REQUIRED"));
    }

    @ExceptionHandler(ChatModel.NotConfiguredException.class)
    ResponseEntity<Map<String, Object>> aiNotConfigured() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", "AI_NOT_CONFIGURED"));
    }

    @ExceptionHandler(SessionPrepService.PlanNotFoundException.class)
    ResponseEntity<Map<String, Object>> planNotFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "PLAN_NOT_FOUND"));
    }

    /** Tipi di allenamento scelti, attrezzatura e durata; predefiniti (palestra) se non ancora salvati. */
    @GetMapping("/preferences")
    public TrainingPreferencesService.Preferences preferences(@AuthenticationPrincipal Jwt jwt) {
        return preferences.get(userId(jwt));
    }

    @org.springframework.web.bind.annotation.PutMapping("/preferences")
    public TrainingPreferencesService.Preferences savePreferences(@AuthenticationPrincipal Jwt jwt,
                                                                  @RequestBody TrainingPreferencesService.Preferences request) {
        return preferences.save(userId(jwt), request);
    }

    // Errori con un codice leggibile dal frontend.

    @ExceptionHandler(TrainingPreferencesService.InvalidPreferencesException.class)
    ResponseEntity<Map<String, Object>> invalidPreferences(TrainingPreferencesService.InvalidPreferencesException e) {
        return ResponseEntity.badRequest().body(Map.of("error", "INVALID_PREFERENCES", "reason", e.reason()));
    }

    @ExceptionHandler(TrainingService.FutureDateException.class)
    ResponseEntity<Map<String, Object>> futureDate() {
        return ResponseEntity.badRequest().body(Map.of("error", "FUTURE_DATE"));
    }

    @ExceptionHandler(TrainingService.InvalidPlanException.class)
    ResponseEntity<Map<String, Object>> invalidPlan() {
        return ResponseEntity.badRequest().body(Map.of("error", "INVALID_PLAN"));
    }

    @ExceptionHandler(TrainingService.UnknownExerciseException.class)
    ResponseEntity<Map<String, Object>> unknownExercise() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "UNKNOWN_EXERCISE"));
    }

    @ExceptionHandler(PlanService.ProfileRequiredException.class)
    ResponseEntity<Map<String, Object>> profileRequired() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "PROFILE_REQUIRED"));
    }

    @ExceptionHandler(PlanService.NoTrainingDaysException.class)
    ResponseEntity<Map<String, Object>> noTrainingDays() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "NO_TRAINING_DAYS"));
    }

    @ExceptionHandler(DailyQuota.LimitReachedException.class)
    ResponseEntity<Map<String, Object>> dailyLimit(DailyQuota.LimitReachedException e) {
        return tooMany("PLAN_DAILY_LIMIT", e.retryAfterSeconds());
    }

    @ExceptionHandler(ChatModel.RateLimitedException.class)
    ResponseEntity<Map<String, Object>> rateLimited(ChatModel.RateLimitedException e) {
        return tooMany("AI_RATE_LIMITED", e.retryAfterSeconds());
    }

    @ExceptionHandler(ChatModel.UnavailableException.class)
    ResponseEntity<Map<String, Object>> unavailable(ChatModel.UnavailableException e) {
        log.warn("Plan generation unavailable: {}", e.getMessage(), e.getCause());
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
