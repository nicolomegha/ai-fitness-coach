
package com.aifitness.fitness;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/fitness")
public class FitnessProfileController {

    private final FitnessProfileService service;

    public FitnessProfileController(
            FitnessProfileService service
    ) {
        this.service = service;
    }

    /** Profilo dell'utente autenticato: 200 se esiste, 404 se non è ancora stato compilato. */
    @GetMapping("/profile")
    public ResponseEntity<FitnessProfileResponse> getProfile(
            @AuthenticationPrincipal Jwt jwt
    ) {

        UUID userId = UUID.fromString(
            jwt.getSubject()
        );

        return ResponseEntity.of(
            service.findProfile(userId)
        );
    }

    @PutMapping("/profile")
    public ResponseEntity<FitnessProfileResponse> saveProfile(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody FitnessProfileRequest request
    ) {

        UUID userId = UUID.fromString(
            jwt.getSubject()
        );

        FitnessProfileResponse response =
            service.saveProfile(userId, request);

        return ResponseEntity.ok(response);
    }
}
