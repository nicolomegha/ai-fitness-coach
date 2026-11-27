package com.aifitness.measurements;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** Misurazioni corporee dell'utente autenticato: ognuno vede e modifica solo le proprie. */
@RestController
@RequestMapping("/api/v1/measurements")
public class MeasurementController {

    private final MeasurementService service;

    public MeasurementController(MeasurementService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<MeasurementResponse> create(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody MeasurementRequest request
    ) {
        MeasurementResponse created = service.create(userId(jwt), request);
        return ResponseEntity
            .created(URI.create("/api/v1/measurements/" + created.id()))
            .body(created);
    }

    @GetMapping
    public List<MeasurementResponse> list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "100") @Min(1) @Max(365) int limit
    ) {
        return service.list(userId(jwt), limit);
    }

    @GetMapping("/trend")
    public MeasurementTrendResponse trend(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "30") @Min(7) @Max(365) int days
    ) {
        return service.trend(userId(jwt), days);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        service.delete(userId(jwt), id);
        return ResponseEntity.noContent().build();
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
