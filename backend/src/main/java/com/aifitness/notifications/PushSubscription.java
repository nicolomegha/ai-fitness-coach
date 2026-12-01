package com.aifitness.notifications;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Iscrizione alle notifiche push di un browser (un utente può averne più d'una). */
@Entity
@Table(name = "push_subscriptions")
public class PushSubscription {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    UUID id;

    @Column(name = "user_id", nullable = false)
    UUID userId;

    @Column(nullable = false, length = 1000)
    String endpoint;

    @Column(nullable = false, length = 200)
    String p256dh;

    @Column(nullable = false, length = 100)
    String auth;

    @Column(name = "created_at", nullable = false)
    Instant createdAt;

    @Column(name = "last_success_at")
    Instant lastSuccessAt;

    protected PushSubscription() {
    }

    PushSubscription(UUID userId, String endpoint, String p256dh, String auth, Instant createdAt) {
        this.userId = userId;
        this.endpoint = endpoint;
        this.p256dh = p256dh;
        this.auth = auth;
        this.createdAt = createdAt;
    }
}
