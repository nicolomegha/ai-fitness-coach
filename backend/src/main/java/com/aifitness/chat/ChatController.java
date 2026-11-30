package com.aifitness.chat;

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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.aifitness.coach.CoachService;

import jakarta.validation.Valid;

/** Chat con il coach (Groq). Richiede autenticazione: è sotto /api/v1/coach/**. */
@RestController
@RequestMapping("/api/v1/coach/chat")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final ChatService service;

    public ChatController(ChatService service) {
        this.service = service;
    }

    @PostMapping
    public ChatResponse chat(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ChatRequest request) {
        return service.reply(UUID.fromString(jwt.getSubject()), request.messages());
    }

    // Errori con un codice leggibile dal frontend (server.error.include-message=never nasconde i messaggi).

    @ExceptionHandler(ChatModel.ConsentRequiredException.class)
    ResponseEntity<Map<String, Object>> aiConsentRequired() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "AI_CONSENT_REQUIRED"));
    }

    @ExceptionHandler(ChatModel.NotConfiguredException.class)
    ResponseEntity<Map<String, Object>> notConfigured() {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error", "CHAT_NOT_CONFIGURED"));
    }

    @ExceptionHandler(CoachService.ProfileRequiredException.class)
    ResponseEntity<Map<String, Object>> profileRequired() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "PROFILE_REQUIRED"));
    }

    @ExceptionHandler(ChatService.InvalidConversationException.class)
    ResponseEntity<Map<String, Object>> invalidConversation() {
        return ResponseEntity.badRequest().body(Map.of("error", "INVALID_CONVERSATION"));
    }

    @ExceptionHandler(ChatService.DailyLimitException.class)
    ResponseEntity<Map<String, Object>> dailyLimit(ChatService.DailyLimitException e) {
        return tooMany("CHAT_DAILY_LIMIT", e.retryAfterSeconds());
    }

    @ExceptionHandler(ChatModel.RateLimitedException.class)
    ResponseEntity<Map<String, Object>> rateLimited(ChatModel.RateLimitedException e) {
        return tooMany("CHAT_RATE_LIMITED", e.retryAfterSeconds());
    }

    @ExceptionHandler(ChatModel.UnavailableException.class)
    ResponseEntity<Map<String, Object>> unavailable(ChatModel.UnavailableException e) {
        log.warn("Chat unavailable: {}", e.getMessage(), e.getCause());
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", "CHAT_UNAVAILABLE"));
    }

    private static ResponseEntity<Map<String, Object>> tooMany(String code, long retryAfterSeconds) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
            .header(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds))
            .body(Map.of("error", code, "retryAfterSeconds", retryAfterSeconds));
    }
}
