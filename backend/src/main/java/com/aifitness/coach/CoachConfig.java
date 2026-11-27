package com.aifitness.coach;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;

/**
 * Sceglie il coach solo da configurazione, senza modifiche al codice:
 * <ul>
 *   <li>{@code COACH_PROVIDER=auto} (default): Claude se è impostata {@code ANTHROPIC_API_KEY}, altrimenti a regole;</li>
 *   <li>{@code COACH_PROVIDER=rules}: sempre il coach gratuito a regole;</li>
 *   <li>{@code COACH_PROVIDER=anthropic}: sempre Claude (il backend non parte se manca la chiave).</li>
 * </ul>
 */
@Configuration
public class CoachConfig {

    private static final Logger log = LoggerFactory.getLogger(CoachConfig.class);

    @Bean
    CoachClient coachClient(
            @Value("${app.coach.provider:auto}") String provider,
            @Value("${app.coach.anthropic-api-key:}") String apiKey
    ) {
        boolean hasKey = apiKey != null && !apiKey.isBlank();
        String mode = provider == null ? "auto" : provider.trim().toLowerCase();

        boolean useClaude = switch (mode) {
            case "rules" -> false;
            case "anthropic" -> {
                if (!hasKey) {
                    throw new IllegalStateException("COACH_PROVIDER=anthropic richiede ANTHROPIC_API_KEY");
                }
                yield true;
            }
            case "auto" -> hasKey;
            default -> throw new IllegalStateException("COACH_PROVIDER non valido: " + provider + " (auto, rules, anthropic)");
        };

        if (!useClaude) {
            log.info("Coach: a regole (gratuito)");
            return new RuleBasedCoachClient();
        }
        log.info("Coach: Claude ({})", AnthropicCoachClient.MODEL);
        return new AnthropicCoachClient(
            AnthropicOkHttpClient.builder()
                .apiKey(apiKey)
                .timeout(Duration.ofSeconds(90))
                .maxRetries(2)
                .build()
        );
    }
}
