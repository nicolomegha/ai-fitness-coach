package com.aifitness.observability;

import java.time.Duration;

import org.springframework.stereotype.Component;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

/**
 * Metriche dell'app: solo conteggi ed esiti, mai dati personali. Esposte in formato Prometheus su
 * {@code /actuator/prometheus} della porta di gestione.
 *
 * <p>Metodi statici, così le classi che registrano un evento non cambiano costruttore. Il registro di Spring arriva
 * quando il bean viene creato; prima (o nei test unitari, senza contesto) si usa un registro locale.
 */
@Component
public class AppMetrics {

    private static volatile MeterRegistry registry = new SimpleMeterRegistry();

    public AppMetrics(MeterRegistry springRegistry) {
        registry = springRegistry;
    }

    /** Chiamate al modello AI: esito ok, consent_required, not_configured, rate_limited, unavailable, error. */
    public static void ai(String kind, String outcome, Duration duration) {
        Timer.builder("formaai.ai.requests")
            .description("Chiamate al modello AI (Groq) per tipo ed esito")
            .tag("kind", kind)
            .tag("outcome", outcome)
            .register(registry)
            .record(duration);
    }

    /** Accessi: success, failure, blocked. */
    public static void login(String outcome) {
        registry.counter("formaai.auth.login", "outcome", outcome).increment();
    }

    /** Notifiche push: sent, gone (iscrizione scaduta), failed. */
    public static void push(String outcome) {
        registry.counter("formaai.push", "outcome", outcome).increment();
    }

    /** Promemoria inviati per tipo: diary, workout, weigh, test. */
    public static void reminder(String kind) {
        registry.counter("formaai.reminders", "kind", kind).increment();
    }

    /** Email di servizio: sent, not_configured, failed. */
    public static void mail(String outcome) {
        registry.counter("formaai.mail", "outcome", outcome).increment();
    }
}
