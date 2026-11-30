package com.aifitness.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.security.JwtService;

/**
 * Sessioni: token di accesso brevi (JWT) più un token di rinnovo lungo e rotante, salvato come hash.
 * Ogni rinnovo revoca il token usato e ne emette uno nuovo della stessa famiglia; se arriva un token già revocato
 * (qualcuno lo ha copiato) si revoca tutta la famiglia e si torna al login.
 */
@Service
public class SessionService {

    private static final Logger log = LoggerFactory.getLogger(SessionService.class);

    private final RefreshTokenRepository tokens;
    private final UserRepository users;
    private final JwtService jwt;
    private final Clock clock;
    private final Duration refreshTtl;

    public SessionService(RefreshTokenRepository tokens, UserRepository users, JwtService jwt, Clock clock,
                          @Value("${app.auth.refresh-days:30}") long refreshDays) {
        this.tokens = tokens;
        this.users = users;
        this.jwt = jwt;
        this.clock = clock;
        this.refreshTtl = Duration.ofDays(refreshDays);
    }

    /** Sessione appena aperta o rinnovata: token di accesso e token di rinnovo in chiaro (da mettere nel cookie). */
    public record Session(User user, String accessToken, String refreshToken, Duration refreshTtl) {}

    @Transactional
    public Session open(User user) {
        return issue(user, UUID.randomUUID());
    }

    /**
     * Rinnova la sessione. Senza propagazione della transazione del chiamante: la revoca per riuso deve restare
     * anche se poi si risponde con un errore.
     */
    @Transactional(noRollbackFor = InvalidRefreshException.class, propagation = Propagation.REQUIRES_NEW)
    public Session refresh(String raw) {
        if (raw == null || raw.isBlank()) throw new InvalidRefreshException();
        Instant now = clock.instant();
        RefreshToken token = tokens.findByTokenHash(Tokens.hash(raw)).orElseThrow(InvalidRefreshException::new);
        if (token.revokedAt != null) {
            // Token già usato o revocato: possibile furto. Si chiude ogni sessione nata da quel login.
            tokens.revokeFamily(token.familyId, now);
            log.warn("Reused refresh token: session family revoked");
            throw new InvalidRefreshException();
        }
        if (!token.expiresAt.isAfter(now)) throw new InvalidRefreshException();
        User user = users.findById(token.userId).orElseThrow(InvalidRefreshException::new);
        token.revokedAt = now;
        return issue(user, token.familyId);
    }

    /** Esci: revoca la famiglia del token presentato (solo questo dispositivo). */
    @Transactional
    public void close(String raw) {
        if (raw == null || raw.isBlank()) return;
        tokens.findByTokenHash(Tokens.hash(raw)).ifPresent(t -> tokens.revokeFamily(t.familyId, clock.instant()));
    }

    /** Chiude tutte le sessioni dell'utente (cambio o recupero password). */
    @Transactional
    public void closeAll(UUID userId) {
        tokens.revokeAllForUser(userId, clock.instant());
    }

    /** Ogni notte elimina i token scaduti da più di un giorno. */
    @Scheduled(cron = "0 30 3 * * *", zone = "Europe/Rome")
    @Transactional
    public void cleanup() {
        tokens.deleteExpiredBefore(clock.instant().minus(Duration.ofDays(1)));
    }

    private Session issue(User user, UUID family) {
        Instant now = clock.instant();
        String raw = Tokens.random();
        tokens.save(new RefreshToken(user.id, family, Tokens.hash(raw), now.plus(refreshTtl), now));
        return new Session(user, jwt.generateToken(user), raw, refreshTtl);
    }

    public static class InvalidRefreshException extends RuntimeException {
        public InvalidRefreshException() {
            super("Invalid refresh token");
        }
    }
}
