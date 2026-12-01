package com.aifitness.checkin;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Check-in settimanale. */
@RestController
@RequestMapping("/api/v1/checkins")
public class CheckInController {

    private final CheckInService service;

    public CheckInController(CheckInService service) {
        this.service = service;
    }

    /** Check-in della settimana conclusa; {@code 204} senza profilo completo. */
    @GetMapping("/latest")
    public ResponseEntity<CheckInService.CheckInResponse> latest(@AuthenticationPrincipal Jwt jwt) {
        return service.latest(userId(jwt)).map(ResponseEntity::ok).orElse(ResponseEntity.noContent().build());
    }

    @GetMapping
    public List<CheckInService.CheckInResponse> history(@AuthenticationPrincipal Jwt jwt) {
        return service.history(userId(jwt));
    }

    @PostMapping("/{weekStart}/seen")
    public ResponseEntity<Void> seen(@AuthenticationPrincipal Jwt jwt,
                                     @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart) {
        return service.markSeen(userId(jwt), weekStart) ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
