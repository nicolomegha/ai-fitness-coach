package com.aifitness.auth;

import java.time.Duration;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.aifitness.observability.AppMetrics;
import com.aifitness.privacy.ConsentService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Registrazione, accesso, rinnovo e chiusura della sessione, verifica dell'email, recupero password. */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);
    static final int LOGIN_FAILURES_PER_EMAIL = 5;
    static final int LOGIN_FAILURES_PER_IP = 20;
    static final Duration HOUR = Duration.ofHours(1);
    static final int MAILS_PER_EMAIL_HOUR = 3;
    static final int MAILS_PER_IP_HOUR = 10;

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final AuthService authService;
    private final SessionService sessions;
    private final AccountSecurityService security;
    private final ConsentService consents;
    private final AttemptLimiter limiter;
    private final RefreshCookie cookie;
    private final int registrationsPerIpHour;
    private final boolean registrationOpen;

    public AuthController(UserRepository users, PasswordEncoder encoder, AuthService authService,
                          SessionService sessions, AccountSecurityService security, ConsentService consents,
                          AttemptLimiter limiter, RefreshCookie cookie,
                          @Value("${app.auth.registrations-per-ip-hour:30}") int registrationsPerIpHour,
                          @Value("${app.auth.registration-open:true}") boolean registrationOpen) {
        this.registrationOpen = registrationOpen;
        this.users = users;
        this.encoder = encoder;
        this.authService = authService;
        this.sessions = sessions;
        this.security = security;
        this.consents = consents;
        this.limiter = limiter;
        this.cookie = cookie;
        this.registrationsPerIpHour = registrationsPerIpHour;
    }

    /**
     * @param healthDataConsent consenso esplicito al trattamento dei dati sulla salute: obbligatorio
     * @param aiConsent         consenso facoltativo alle funzioni AI (invio di dati a Groq)
     */
    public record RegisterRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 12, max = 128) String password,
            @NotNull @AssertTrue Boolean healthDataConsent,
            Boolean aiConsent
    ) {}

    /** @param verificationSent l'email di conferma è partita (se no, l'app propone di inviarla di nuovo) */
    public record RegisterResponse(UUID id, String email, boolean verificationSent) {}

    public record LoginRequest(String email, String password) {}

    public record LoginResponse(UUID id, String email, String accessToken, String tokenType, boolean emailVerified) {
        static LoginResponse of(SessionService.Session s) {
            return new LoginResponse(s.user().id, s.user().email, s.accessToken(), "Bearer", s.user().isEmailVerified());
        }
    }

    public record TokenRequest(@NotBlank @Size(max = 100) String token) {}

    public record ForgotRequest(@NotBlank @Email String email) {}

    public record ResetRequest(@NotBlank @Size(max = 100) String token, @NotBlank @Size(min = 12, max = 128) String password) {}

    @Transactional
    @PostMapping("/register")
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest req, HttpServletRequest http) {
        // Istanza personale: dopo aver creato il proprio account si chiudono le iscrizioni (REGISTRATION_OPEN=false).
        if (!registrationOpen) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "REGISTRATION_CLOSED"));
        }
        String ipKey = "register:ip:" + http.getRemoteAddr();
        check(ipKey, registrationsPerIpHour, HOUR);
        limiter.record(ipKey, HOUR);

        String email = AuthService.normalize(req.email());
        if (users.existsByEmail(email)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "EMAIL_ALREADY_REGISTERED"));
        }
        User user = users.save(new User(email, encoder.encode(req.password())));
        consents.record(user.id, ConsentService.HEALTH_DATA, true);
        consents.record(user.id, ConsentService.AI_PROCESSING, Boolean.TRUE.equals(req.aiConsent()));
        boolean sent = security.sendVerification(user);
        return ResponseEntity.status(HttpStatus.CREATED).body(new RegisterResponse(user.id, user.email, sent));
    }

    /**
     * Dopo {@value #LOGIN_FAILURES_PER_EMAIL} tentativi sbagliati in 15 minuti per la stessa email (o
     * {@value #LOGIN_FAILURES_PER_IP} dallo stesso indirizzo) risponde 429 senza nemmeno controllare la password.
     */
    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest req, HttpServletRequest http) {
        String emailKey = "login:email:" + AuthService.normalize(req.email());
        String ipKey = "login:ip:" + http.getRemoteAddr();
        try {
            check(emailKey, LOGIN_FAILURES_PER_EMAIL, LOGIN_WINDOW);
            check(ipKey, LOGIN_FAILURES_PER_IP, LOGIN_WINDOW);
        } catch (AttemptLimiter.TooManyAttemptsException e) {
            AppMetrics.login("blocked");
            throw e;
        }

        var user = authService.authenticate(req.email(), req.password());
        if (user.isEmpty()) {
            limiter.record(emailKey, LOGIN_WINDOW);
            limiter.record(ipKey, LOGIN_WINDOW);
            AppMetrics.login("failure");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "INVALID_CREDENTIALS"));
        }
        limiter.reset(emailKey);
        AppMetrics.login("success");
        return withSession(sessions.open(user.get()));
    }

    /** Nuovo token di accesso dal cookie di rinnovo (che viene sostituito). */
    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(@CookieValue(name = RefreshCookie.NAME, required = false) String token) {
        try {
            return withSession(sessions.refresh(token));
        } catch (SessionService.InvalidRefreshException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).headers(cookie.clear())
                .body(Map.of("error", "INVALID_REFRESH"));
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@CookieValue(name = RefreshCookie.NAME, required = false) String token) {
        sessions.close(token);
        return ResponseEntity.noContent().headers(cookie.clear()).build();
    }

    @PostMapping("/verify-email")
    public ResponseEntity<Void> verifyEmail(@Valid @RequestBody TokenRequest req) {
        security.verifyEmail(req.token());
        return ResponseEntity.noContent().build();
    }

    /** Risponde sempre 202, che l'email esista o no. */
    @PostMapping("/password/forgot")
    public ResponseEntity<Void> forgot(@Valid @RequestBody ForgotRequest req, HttpServletRequest http) {
        mailAllowed(AuthService.normalize(req.email()), http);
        security.requestPasswordReset(req.email());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/password/reset")
    public ResponseEntity<Void> reset(@Valid @RequestBody ResetRequest req) {
        security.resetPassword(req.token(), req.password());
        return ResponseEntity.noContent().headers(cookie.clear()).build();
    }

    /** Limite alle email inviate su richiesta, per indirizzo di destinazione e per IP. */
    void mailAllowed(String email, HttpServletRequest http) {
        String emailKey = "mail:email:" + email;
        String ipKey = "mail:ip:" + http.getRemoteAddr();
        check(emailKey, MAILS_PER_EMAIL_HOUR, HOUR);
        check(ipKey, MAILS_PER_IP_HOUR, HOUR);
        limiter.record(emailKey, HOUR);
        limiter.record(ipKey, HOUR);
    }

    private void check(String key, int limit, Duration window) {
        OptionalLong wait = limiter.blockedFor(key, limit, window);
        if (wait.isPresent()) throw new AttemptLimiter.TooManyAttemptsException(wait.getAsLong());
    }

    private ResponseEntity<LoginResponse> withSession(SessionService.Session s) {
        return ResponseEntity.ok().headers(cookie.set(s.refreshToken(), s.refreshTtl())).body(LoginResponse.of(s));
    }

    @ExceptionHandler(AttemptLimiter.TooManyAttemptsException.class)
    ResponseEntity<Map<String, Object>> tooMany(AttemptLimiter.TooManyAttemptsException e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
            .header(HttpHeaders.RETRY_AFTER, String.valueOf(e.retryAfterSeconds()))
            .body(Map.of("error", "TOO_MANY_ATTEMPTS", "retryAfterSeconds", e.retryAfterSeconds()));
    }

    @ExceptionHandler(AccountSecurityService.InvalidTokenException.class)
    ResponseEntity<Map<String, Object>> invalidToken() {
        return ResponseEntity.badRequest().body(Map.of("error", "INVALID_TOKEN"));
    }
}
