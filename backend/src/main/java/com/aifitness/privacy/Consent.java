package com.aifitness.privacy;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Una scelta di consenso; le righe non si modificano mai (registro). */
@Entity
@Table(name = "consents")
public class Consent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "type", nullable = false, length = 20)
    private String type;

    @Column(name = "granted", nullable = false)
    private boolean granted;

    @Column(name = "policy_version", nullable = false, length = 20)
    private String policyVersion;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Consent() {
        // Richiesto da JPA
    }

    public Consent(UUID userId, String type, boolean granted, String policyVersion, Instant createdAt) {
        this.userId = userId;
        this.type = type;
        this.granted = granted;
        this.policyVersion = policyVersion;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getType() { return type; }
    public boolean isGranted() { return granted; }
    public String getPolicyVersion() { return policyVersion; }
    public Instant getCreatedAt() { return createdAt; }
}
