package com.aifitness.privacy;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Consensi, esportazione e cancellazione dei dati dell'utente autenticato. */
@RestController
@RequestMapping("/api/v1/users/me")
public class AccountController {

    private final ConsentService consents;
    private final AccountService accounts;
    private final Clock clock;

    public AccountController(ConsentService consents, AccountService accounts, Clock clock) {
        this.consents = consents;
        this.accounts = accounts;
        this.clock = clock;
    }

    public record ConsentRequest(@NotNull @Pattern(regexp = "HEALTH_DATA|AI_PROCESSING") String type, @NotNull Boolean granted) {}

    public record DeleteRequest(String password) {}

    @GetMapping("/consents")
    public ConsentService.Status consents(@AuthenticationPrincipal Jwt jwt) {
        return consents.status(userId(jwt));
    }

    @PostMapping("/consents")
    public ConsentService.Status record(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ConsentRequest request) {
        return consents.record(userId(jwt), request.type(), request.granted());
    }

    /** Tutti i dati in un file JSON da scaricare. */
    @GetMapping("/export")
    public ResponseEntity<Map<String, Object>> export(@AuthenticationPrincipal Jwt jwt) {
        String file = "formaai-dati-" + LocalDate.now(clock) + ".json";
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file + "\"")
            .body(accounts.export(userId(jwt)));
    }

    /** Elimina definitivamente l'account e tutti i dati; serve la password. */
    @DeleteMapping
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt, @RequestBody DeleteRequest request) {
        accounts.delete(userId(jwt), request.password());
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler(AccountService.WrongPasswordException.class)
    ResponseEntity<Map<String, Object>> wrongPassword() {
        // 403 e non 401: il token è valido, è la password di conferma a essere sbagliata.
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "WRONG_PASSWORD"));
    }

    @ExceptionHandler(AccountService.UserNotFoundException.class)
    ResponseEntity<Map<String, Object>> notFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "USER_NOT_FOUND"));
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
