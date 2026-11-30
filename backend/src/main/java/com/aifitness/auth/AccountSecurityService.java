package com.aifitness.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.mail.Mailer;

/** Verifica dell'email, recupero e cambio della password. */
@Service
public class AccountSecurityService {

    static final Duration VERIFY_TTL = Duration.ofHours(48);
    static final Duration RESET_TTL = Duration.ofMinutes(30);

    private final UserRepository users;
    private final OneTimeTokenRepository tokens;
    private final PasswordEncoder encoder;
    private final SessionService sessions;
    private final Mailer mailer;
    private final Clock clock;
    private final String frontendUrl;

    public AccountSecurityService(UserRepository users, OneTimeTokenRepository tokens, PasswordEncoder encoder,
                                  SessionService sessions, Mailer mailer, Clock clock,
                                  @Value("${app.frontend-url:http://localhost:5173}") String frontendUrl) {
        this.users = users;
        this.tokens = tokens;
        this.encoder = encoder;
        this.sessions = sessions;
        this.mailer = mailer;
        this.clock = clock;
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
    }

    /** Invia il link di conferma dell'indirizzo. @return {@code false} se l'email non è partita */
    @Transactional
    public boolean sendVerification(User user) {
        if (user.isEmailVerified()) throw new AlreadyVerifiedException();
        String raw = create(user.id, OneTimeToken.EMAIL_VERIFY, VERIFY_TTL);
        return mailer.send(user.email, "Conferma la tua email - FormaAI", """
            Ciao,

            per confermare l'indirizzo del tuo account FormaAI apri questo link:

            %s/?verify=%s

            Il link vale 48 ore. Se non hai creato tu l'account, ignora questa email.
            """.formatted(frontendUrl, raw));
    }

    @Transactional
    public void verifyEmail(String raw) {
        UUID userId = consume(raw, OneTimeToken.EMAIL_VERIFY).orElseThrow(InvalidTokenException::new);
        User user = users.findById(userId).orElseThrow(InvalidTokenException::new);
        if (user.emailVerifiedAt == null) user.emailVerifiedAt = clock.instant();
    }

    /**
     * Invia il link per scegliere una nuova password, se l'email corrisponde a un account. Chi chiama risponde
     * sempre allo stesso modo, così non si scopre quali email sono registrate.
     */
    @Transactional
    public void requestPasswordReset(String email) {
        users.findByEmail(AuthService.normalize(email)).ifPresent(user -> {
            String raw = create(user.id, OneTimeToken.PASSWORD_RESET, RESET_TTL);
            mailer.send(user.email, "Reimposta la password - FormaAI", """
                Ciao,

                abbiamo ricevuto una richiesta di reimpostare la password del tuo account FormaAI.
                Per sceglierne una nuova apri questo link:

                %s/?reset=%s

                Il link vale 30 minuti e si può usare una volta sola. Se non sei stato tu, ignora questa email:
                la password attuale resta valida.
                """.formatted(frontendUrl, raw));
        });
    }

    /** Nuova password da link: conferma anche l'email (il link è arrivato lì) e chiude tutte le sessioni. */
    @Transactional
    public void resetPassword(String raw, String newPassword) {
        UUID userId = consume(raw, OneTimeToken.PASSWORD_RESET).orElseThrow(InvalidTokenException::new);
        User user = users.findById(userId).orElseThrow(InvalidTokenException::new);
        Instant now = clock.instant();
        setPassword(user, newPassword, now);
        if (user.emailVerifiedAt == null) user.emailVerifiedAt = now;
        tokens.invalidateAll(userId, OneTimeToken.PASSWORD_RESET, now);
    }

    /** Cambio password dal profilo: chiude tutte le sessioni e ne apre una nuova per questo dispositivo. */
    @Transactional
    public SessionService.Session changePassword(UUID userId, String currentPassword, String newPassword) {
        User user = users.findById(userId).orElseThrow(InvalidTokenException::new);
        if (currentPassword == null || !encoder.matches(currentPassword, user.passwordHash)) throw new WrongPasswordException();
        setPassword(user, newPassword, clock.instant());
        return sessions.open(user);
    }

    private void setPassword(User user, String password, Instant now) {
        user.passwordHash = encoder.encode(password);
        user.passwordChangedAt = now;
        users.saveAndFlush(user);
        sessions.closeAll(user.id);
    }

    private String create(UUID userId, String purpose, Duration ttl) {
        Instant now = clock.instant();
        String raw = Tokens.random();
        tokens.save(new OneTimeToken(userId, purpose, Tokens.hash(raw), now.plus(ttl), now));
        return raw;
    }

    private Optional<UUID> consume(String raw, String purpose) {
        if (raw == null || raw.isBlank() || raw.length() > 100) return Optional.empty();
        Instant now = clock.instant();
        return tokens.findByTokenHashAndPurpose(Tokens.hash(raw), purpose)
            .filter(t -> t.usedAt == null && t.expiresAt.isAfter(now))
            .map(t -> {
                t.usedAt = now;
                return t.userId;
            });
    }

    public static class InvalidTokenException extends RuntimeException {
        public InvalidTokenException() {
            super("Invalid or expired token");
        }
    }

    public static class WrongPasswordException extends RuntimeException {
        public WrongPasswordException() {
            super("Wrong password");
        }
    }

    public static class AlreadyVerifiedException extends RuntimeException {
        public AlreadyVerifiedException() {
            super("Email already verified");
        }
    }
}
