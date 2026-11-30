package com.aifitness.auth;

import java.time.Instant;
import java.util.UUID;


import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Token monouso inviato per email (verifica dell'indirizzo o recupero password); si salva solo l'hash. */
@Entity
@Table(name = "one_time_tokens")
public class OneTimeToken {

    public static final String EMAIL_VERIFY = "EMAIL_VERIFY";
    public static final String PASSWORD_RESET = "PASSWORD_RESET";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    UUID id;

    @Column(name = "user_id", nullable = false)
    UUID userId;

    @Column(nullable = false, length = 20)
    String purpose;

    @Column(name = "token_hash", nullable = false, length = 64)
    String tokenHash;

    @Column(name = "expires_at", nullable = false)
    Instant expiresAt;

    @Column(name = "used_at")
    Instant usedAt;

    @Column(name = "created_at", nullable = false)
    Instant createdAt;

    protected OneTimeToken() {
    }

    OneTimeToken(UUID userId, String purpose, String tokenHash, Instant expiresAt, Instant createdAt) {
        this.userId = userId;
        this.purpose = purpose;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }
}
