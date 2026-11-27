package com.aifitness.coach;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.anthropic.models.beta.messages.MessageCreateParams;

/** Verifica la richiesta senza chiamare l'API: la build valida anche lo schema JSON derivato da CoachAdvice. */
class AnthropicCoachClientTest {

    @Test
    void buildsStructuredRequestWithFallbackAndSchema() {
        MessageCreateParams params = AnthropicCoachClient.buildParams("Profilo: ...").rawParams();

        assertEquals("claude-opus-5-5", params.model().asString());
        assertEquals(16000L, params.maxTokens());
        assertTrue(params.fallbacks().isPresent(), "fallback lato server attivo");
        assertTrue(params.betas().orElseThrow().stream()
            .anyMatch(b -> b.asString().startsWith("server-side-fallback")));

        String outputConfig = params.outputConfig().orElseThrow().toString();
        assertTrue(outputConfig.contains("observations") && outputConfig.contains("suggestions")
            && outputConfig.contains("caution"), "lo schema contiene i campi di CoachAdvice: " + outputConfig);
        assertTrue(outputConfig.toLowerCase().contains("medium"), "effort medium");
    }
}
