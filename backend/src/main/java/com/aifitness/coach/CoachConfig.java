package com.aifitness.coach;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;

@Configuration
public class CoachConfig {

    /**
     * Con ANTHROPIC_API_KEY impostata il coach usa Claude; senza, risponde "non configurato"
     * e il resto dell'app funziona normalmente.
     */
    @Bean
    CoachClient coachClient(@Value("${app.coach.anthropic-api-key:}") String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            return userData -> {
                throw new CoachClient.NotConfiguredException();
            };
        }
        return new AnthropicCoachClient(
            AnthropicOkHttpClient.builder()
                .apiKey(apiKey)
                .timeout(Duration.ofSeconds(90))
                .maxRetries(2)
                .build()
        );
    }
}
