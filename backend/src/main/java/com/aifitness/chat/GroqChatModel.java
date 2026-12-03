package com.aifitness.chat;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Chat completions di Groq (API compatibile OpenAI), modello predefinito {@code openai/gpt-oss-120b}.
 * Documentazione: https://console.groq.com/docs/api-reference#chat-create
 */
@Component
public class GroqChatModel implements ChatModel {

    /** Comprende anche i token di ragionamento del modello. */
    static final int MAX_COMPLETION_TOKENS = 1200;
    /** Un pasto con molti alimenti richiede più spazio di una risposta in chat. */
    static final int MAX_JSON_COMPLETION_TOKENS = 2000;

    private final RestClient http;
    private final String apiKey;
    private final String model;
    /** Modello che legge le immagini (foto dei pasti). */
    private final String visionModel;

    public GroqChatModel(
            RestClient.Builder builder,
            @Value("${app.chat.groq-api-key:}") String apiKey,
            @Value("${app.chat.model:openai/gpt-oss-120b}") String model,
            @Value("${app.chat.base-url:https://api.groq.com/openai/v1}") String baseUrl,
            @Value("${app.chat.vision-model:qwen/qwen3.8-27b}") String visionModel
    ) {
        this.visionModel = visionModel;
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        factory.setReadTimeout(Duration.ofSeconds(45));
        this.http = builder.baseUrl(baseUrl).requestFactory(factory).build();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
    }

    @Override
    public String reply(String system, List<ChatMessage> messages) {
        List<Map<String, String>> payload = new ArrayList<>();
        payload.add(Map.of("role", "system", "content", system));
        messages.forEach(m -> payload.add(Map.of("role", m.role(), "content", m.content())));

        return complete(new HashMap<>(Map.of(
            "model", model,
            "messages", payload,
            "max_completion_tokens", MAX_COMPLETION_TOKENS,
            // Ragionamento breve: risposte rapide e meno token consumati dalla quota.
            "reasoning_effort", "low",
            // Il ragionamento non torna nella risposta: arriva solo il testo per l'utente.
            "include_reasoning", false)));
    }

    @Override
    public String replyJson(String system, String user) {
        return replyJson(system, user, MAX_JSON_COMPLETION_TOKENS);
    }

    @Override
    public String replyJson(String system, String user, int maxCompletionTokens) {
        return complete(new HashMap<>(Map.of(
            "model", model,
            "messages", List.of(
                Map.of("role", "system", "content", system),
                Map.of("role", "user", "content", user)),
            "max_completion_tokens", maxCompletionTokens,
            "reasoning_effort", "low",
            "include_reasoning", false,
            // Modalità JSON: il modello risponde con un oggetto JSON valido.
            "response_format", Map.of("type", "json_object"))));
    }

    @Override
    public String replyJsonWithImage(String system, String text, String jpegBase64) {
        return replyJsonWithImage(system, text, jpegBase64, MAX_JSON_COMPLETION_TOKENS);
    }

    @Override
    public String replyJsonWithImage(String system, String text, String jpegBase64, int maxCompletionTokens) {
        // Solo JPEG: con il PNG il modello vede un'immagine vuota (verificato), l'app converte sempre le foto.
        List<Map<String, Object>> content = List.of(
            Map.of("type", "text", "text", text),
            Map.of("type", "image_url", "image_url", Map.of("url", "data:image/jpeg;base64," + jpegBase64)));
        return complete(new HashMap<>(Map.of(
            "model", visionModel,
            "messages", List.of(
                Map.of("role", "system", "content", system),
                Map.of("role", "user", "content", content)),
            "max_completion_tokens", maxCompletionTokens,
            "response_format", Map.of("type", "json_object"))));
    }

    private String complete(Map<String, Object> body) {
        if (apiKey.isEmpty()) {
            throw new NotConfiguredException();
        }

        CompletionResponse response;
        try {
            response = http.post()
                .uri("/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .headers(h -> h.setBearerAuth(apiKey))
                .body(body)
                .retrieve()
                .body(CompletionResponse.class);
        } catch (HttpClientErrorException.TooManyRequests e) {
            throw new RateLimitedException(retryAfter(e));
        } catch (HttpClientErrorException e) {
            throw new UnavailableException("Groq rejected the request: " + e.getStatusCode(), e);
        } catch (RestClientException e) {
            throw new UnavailableException("Groq unavailable", e);
        }

        if (response == null || response.choices() == null || response.choices().isEmpty()) {
            throw new UnavailableException("Empty Groq response", null);
        }
        String content = response.choices().get(0).message() == null ? null : response.choices().get(0).message().content();
        if (content == null || content.isBlank()) {
            throw new UnavailableException("Groq returned no text (finish_reason=" + response.choices().get(0).finishReason() + ")", null);
        }
        return content.trim();
    }

    private static long retryAfter(HttpClientErrorException e) {
        String header = e.getResponseHeaders() == null ? null : e.getResponseHeaders().getFirst("retry-after");
        try {
            return header == null ? 60 : Math.max(1, (long) Math.ceil(Double.parseDouble(header)));
        } catch (NumberFormatException ex) {
            return 60;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record CompletionResponse(List<Choice> choices) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Choice(Message message, @JsonProperty("finish_reason") String finishReason) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Message(String role, String content) {}
}
