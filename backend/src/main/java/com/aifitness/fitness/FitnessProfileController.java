
package com.aifitness.fitness;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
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
