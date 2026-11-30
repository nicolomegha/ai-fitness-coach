package com.aifitness.auth;

import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;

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

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Operazioni di sicurezza sull'account autenticato: cambio password e nuovo invio della verifica. */
@RestController
@RequestMapping("/api/v1/users/me")
public class AccountSecurityController {

    private final AccountSecurityService security;
    private final UserRepository users;
    private final AttemptLimiter limiter;
    private final RefreshCookie cookie;

    public AccountSecurityController(AccountSecurityService security, UserRepository users, AttemptLimiter limiter,
                                     RefreshCookie cookie) {
        this.security = security;
        this.users = users;
        this.limiter = limiter;
        this.cookie = cookie;
    }

    public record ChangePasswordRequest(String currentPassword, @NotBlank @Size(min = 12, max = 128) String newPassword) {}

    /** Cambia password: le altre sessioni si chiudono, questa continua con token nuovi. */
    @PostMapping("/password")
    public ResponseEntity<AuthController.LoginResponse> changePassword(@AuthenticationPrincipal Jwt jwt,
                                                                       @Valid @RequestBody ChangePasswordRequest req) {
        UUID userId = UUID.fromString(jwt.getSubject());
        String key = "password:user:" + userId;
        OptionalLong wait = limiter.blockedFor(key, AuthController.LOGIN_FAILURES_PER_EMAIL, AuthController.LOGIN_WINDOW);
        if (wait.isPresent()) throw new AttemptLimiter.TooManyAttemptsException(wait.getAsLong());
        try {
            SessionService.Session s = security.changePassword(userId, req.currentPassword(), req.newPassword());
            limiter.reset(key);
            return ResponseEntity.ok().headers(cookie.set(s.refreshToken(), s.refreshTtl()))
                .body(AuthController.LoginResponse.of(s));
        } catch (AccountSecurityService.WrongPasswordException e) {
            limiter.record(key, AuthController.LOGIN_WINDOW);
            throw e;
        }
    }

    /** Invia di nuovo il link di conferma dell'email. */
    @PostMapping("/verification")
    public ResponseEntity<Map<String, Object>> resendVerification(@AuthenticationPrincipal Jwt jwt) {
        User user = users.findById(UUID.fromString(jwt.getSubject()))
            .orElseThrow(AccountSecurityService.InvalidTokenException::new);
        String key = "mail:email:" + user.email;
        OptionalLong wait = limiter.blockedFor(key, AuthController.MAILS_PER_EMAIL_HOUR, AuthController.HOUR);
        if (wait.isPresent()) throw new AttemptLimiter.TooManyAttemptsException(wait.getAsLong());
        limiter.record(key, AuthController.HOUR);
        boolean sent = security.sendVerification(user);
        return ResponseEntity.status(sent ? HttpStatus.ACCEPTED : HttpStatus.SERVICE_UNAVAILABLE)
            .body(Map.of("sent", sent));
    }

    @ExceptionHandler(AccountSecurityService.WrongPasswordException.class)
    ResponseEntity<Map<String, Object>> wrongPassword() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "WRONG_PASSWORD"));
    }

    @ExceptionHandler(AccountSecurityService.AlreadyVerifiedException.class)
    ResponseEntity<Map<String, Object>> alreadyVerified() {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "ALREADY_VERIFIED"));
    }

    @ExceptionHandler(AttemptLimiter.TooManyAttemptsException.class)
    ResponseEntity<Map<String, Object>> tooMany(AttemptLimiter.TooManyAttemptsException e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
            .header(HttpHeaders.RETRY_AFTER, String.valueOf(e.retryAfterSeconds()))
            .body(Map.of("error", "TOO_MANY_ATTEMPTS", "retryAfterSeconds", e.retryAfterSeconds()));
    }
}
