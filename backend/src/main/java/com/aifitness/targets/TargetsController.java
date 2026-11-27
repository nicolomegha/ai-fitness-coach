package com.aifitness.targets;

import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Obiettivi giornalieri (calorie, macronutrienti, acqua, allenamenti) dell'utente autenticato. */
@RestController
@RequestMapping("/api/v1/fitness")
public class TargetsController {

    private final TargetsService service;

    public TargetsController(TargetsService service) {
        this.service = service;
    }

    @GetMapping("/targets")
    public TargetCalculator.Targets targets(@AuthenticationPrincipal Jwt jwt) {
        return service.targetsFor(UUID.fromString(jwt.getSubject()));
    }

    @ExceptionHandler(TargetsService.ProfileRequiredException.class)
    ResponseEntity<Map<String, Object>> profileRequired() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "PROFILE_REQUIRED"));
    }

    @ExceptionHandler(TargetsService.ProfileIncompleteException.class)
    ResponseEntity<Map<String, Object>> profileIncomplete(TargetsService.ProfileIncompleteException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(Map.of("error", "PROFILE_INCOMPLETE", "missing", e.missing()));
    }
}
