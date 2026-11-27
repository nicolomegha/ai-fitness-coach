package com.aifitness.coach;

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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Coach AI: legge l'ultimo consiglio o ne genera uno nuovo per l'utente autenticato. */
@RestController
@RequestMapping("/api/v1/coach")
public class CoachController {

    private static final Logger log = LoggerFactory.getLogger(CoachController.class);

    private final CoachService service;

    public CoachController(CoachService service) {
        this.service = service;
    }

    @GetMapping("/advice/latest")
    public ResponseEntity<CoachAdviceResponse> latest(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.of(service.latest(userId(jwt)));
    }

    @PostMapping("/advice")
    public ResponseEntity<CoachAdviceResponse> generate(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.generate(userId(jwt)));
    }

    // Errori con un codice leggibile dal frontend (server.error.include-message=never nasconde i messaggi).

    @ExceptionHandler(CoachClient.NotConfiguredException.class)
    ResponseEntity<Map<String, Object>> notConfigured() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", "COACH_NOT_CONFIGURED"));
    }

    @ExceptionHandler(CoachService.ProfileRequiredException.class)
    ResponseEntity<Map<String, Object>> profileRequired() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "PROFILE_REQUIRED"));
    }

    @ExceptionHandler(CoachService.CooldownException.class)
    ResponseEntity<Map<String, Object>> cooldown(CoachService.CooldownException e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
            .header(HttpHeaders.RETRY_AFTER, String.valueOf(e.retryAfterSeconds()))
            .body(Map.of("error", "COACH_COOLDOWN", "retryAfterSeconds", e.retryAfterSeconds()));
    }

    @ExceptionHandler(CoachClient.UnavailableException.class)
    ResponseEntity<Map<String, Object>> unavailable(CoachClient.UnavailableException e) {
        log.warn("Coach AI unavailable: {}", e.getMessage(), e.getCause());
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", "COACH_UNAVAILABLE"));
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
