package com.aifitness.notifications;

import java.time.Duration;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.aifitness.auth.AttemptLimiter;

/** Notifiche push e promemoria dell'utente autenticato. */
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private static final Duration HOUR = Duration.ofHours(1);
    private static final int TESTS_PER_HOUR = 5;

    private final NotificationService service;
    private final AttemptLimiter limiter;

    public NotificationController(NotificationService service, AttemptLimiter limiter) {
        this.service = service;
        this.limiter = limiter;
    }

    public record EndpointRequest(String endpoint) {}

    @GetMapping
    public NotificationService.Config config(@AuthenticationPrincipal Jwt jwt) {
        return service.config(userId(jwt));
    }

    @PostMapping("/subscriptions")
    public ResponseEntity<Void> subscribe(@AuthenticationPrincipal Jwt jwt, @RequestBody NotificationService.SubscriptionRequest req) {
        service.subscribe(userId(jwt), req);
        return ResponseEntity.noContent().build();
    }

    /** Disattiva le notifiche su un dispositivo (es. uscendo dall'account). */
    @DeleteMapping("/subscriptions")
    public ResponseEntity<Void> unsubscribe(@AuthenticationPrincipal Jwt jwt, @RequestBody EndpointRequest req) {
        if (req != null && req.endpoint() != null) service.unsubscribe(userId(jwt), req.endpoint());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/reminders")
    public NotificationService.Reminders saveReminders(@AuthenticationPrincipal Jwt jwt,
                                                       @RequestBody NotificationService.Reminders req) {
        return service.saveReminders(userId(jwt), req);
    }

    @PostMapping("/test")
    public ResponseEntity<Map<String, Object>> test(@AuthenticationPrincipal Jwt jwt) {
        UUID user = userId(jwt);
        String key = "push-test:" + user;
        OptionalLong wait = limiter.blockedFor(key, TESTS_PER_HOUR, HOUR);
        if (wait.isPresent()) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .body(Map.of("error", "TOO_MANY_ATTEMPTS", "retryAfterSeconds", wait.getAsLong()));
        }
        limiter.record(key, HOUR);
        return ResponseEntity.ok(Map.of("sent", service.sendTest(user)));
    }

    @ExceptionHandler(NotificationService.InvalidRequestException.class)
    ResponseEntity<Map<String, Object>> invalid(NotificationService.InvalidRequestException e) {
        HttpStatus status = switch (e.code()) {
            case "PUSH_NOT_CONFIGURED" -> HttpStatus.SERVICE_UNAVAILABLE;
            case "NO_SUBSCRIPTION" -> HttpStatus.CONFLICT;
            default -> HttpStatus.BAD_REQUEST;
        };
        return ResponseEntity.status(status).body(Map.of("error", e.code()));
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
