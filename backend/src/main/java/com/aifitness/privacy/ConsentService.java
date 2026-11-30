package com.aifitness.privacy;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.chat.ChatModel;

/**
 * Consensi dell'utente. Un consenso vale solo se l'ultima scelta è "sì" e riguarda la versione in vigore
 * dell'informativa: quando l'informativa cambia ({@code app.privacy.policy-version}) va chiesto di nuovo.
 */
@Service
public class ConsentService {

    public static final String HEALTH_DATA = "HEALTH_DATA";
    public static final String AI_PROCESSING = "AI_PROCESSING";

    private final ConsentRepository consents;
    private final Clock clock;
    private final String policyVersion;

    public ConsentService(ConsentRepository consents, Clock clock,
                          @Value("${app.privacy.policy-version:2026-12-01}") String policyVersion) {
        this.consents = consents;
        this.clock = clock;
        this.policyVersion = policyVersion;
    }

    public String policyVersion() {
        return policyVersion;
    }

    /** @param at quando è stata fatta l'ultima scelta; {@code null} se mai */
    public record Choice(boolean granted, boolean upToDate, String version, Instant at) {}

    public record Status(String currentVersion, Choice healthData, Choice ai) {}

    @Transactional(readOnly = true)
    public Status status(UUID userId) {
        return new Status(policyVersion, choice(userId, HEALTH_DATA), choice(userId, AI_PROCESSING));
    }

    @Transactional
    public Status record(UUID userId, String type, boolean granted) {
        if (!HEALTH_DATA.equals(type) && !AI_PROCESSING.equals(type)) throw new IllegalArgumentException("Unknown consent " + type);
        consents.save(new Consent(userId, type, granted, policyVersion, clock.instant()));
        return status(userId);
    }

    @Transactional(readOnly = true)
    public boolean hasHealthDataConsent(UUID userId) {
        return valid(choice(userId, HEALTH_DATA));
    }

    @Transactional(readOnly = true)
    public boolean hasAiConsent(UUID userId) {
        return valid(choice(userId, AI_PROCESSING));
    }

    /** Lancia {@link ChatModel.ConsentRequiredException} se l'utente non ha dato il consenso alle funzioni AI. */
    public void requireAiConsent(UUID userId) {
        if (!hasAiConsent(userId)) throw new ChatModel.ConsentRequiredException();
    }

    private static boolean valid(Choice c) {
        return c.granted() && c.upToDate();
    }

    private Choice choice(UUID userId, String type) {
        return consents.findFirstByUserIdAndTypeOrderByCreatedAtDesc(userId, type)
            .map(c -> new Choice(c.isGranted(), policyVersion.equals(c.getPolicyVersion()), c.getPolicyVersion(), c.getCreatedAt()))
            .orElse(new Choice(false, false, null, null));
    }
}
