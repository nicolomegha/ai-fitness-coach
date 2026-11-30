package com.aifitness.overview;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Panoramica della pagina iniziale ("Oggi") dell'utente autenticato. */
@RestController
@RequestMapping("/api/v1/overview")
public class OverviewController {

    private final OverviewService service;

    public OverviewController(OverviewService service) {
        this.service = service;
    }

    @GetMapping
    public OverviewService.OverviewResponse overview(@AuthenticationPrincipal Jwt jwt) {
        return service.overview(UUID.fromString(jwt.getSubject()));
    }
}
