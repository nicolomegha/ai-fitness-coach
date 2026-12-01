package com.aifitness.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

/** Client Groq contro un server HTTP locale che imita l'API: nessuna chiamata reale, nessuna quota consumata. */
class GroqChatModelTest {

    private HttpServer server;
    private final AtomicReference<String> lastBody = new AtomicReference<>();
    private final AtomicReference<String> lastAuth = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String responseBody = "";
    private volatile String retryAfter = null;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/openai/v1/chat/completions", exchange -> {
            lastBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            lastAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            if (retryAfter != null) exchange.getResponseHeaders().add("retry-after", retryAfter);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private GroqChatModel model(String key) {
        return new GroqChatModel(RestClient.builder(), key, "openai/gpt-oss-120b",
            "http://127.0.0.1:" + server.getAddress().getPort() + "/openai/v1", "qwen/qwen3.8-27b");
    }

    @Test
    void sendsExpectedRequestAndReturnsText() throws Exception {
        responseBody = """
            {"id":"x","choices":[{"index":0,"message":{"role":"assistant","content":"  Prova 3 allenamenti a settimana.  "},"finish_reason":"stop"}]}
            """;

        String reply = model("gsk_test").reply("Sei il coach.", List.of(new ChatMessage("user", "Quante volte mi alleno?")));

        assertEquals("Prova 3 allenamenti a settimana.", reply);
        assertEquals("Bearer gsk_test", lastAuth.get());
        JsonNode body = new ObjectMapper().readTree(lastBody.get());
        assertEquals("openai/gpt-oss-120b", body.get("model").asText());
        assertEquals("low", body.get("reasoning_effort").asText());
        assertEquals(false, body.get("include_reasoning").asBoolean());
        assertEquals(GroqChatModel.MAX_COMPLETION_TOKENS, body.get("max_completion_tokens").asInt());
        assertEquals("system", body.get("messages").get(0).get("role").asText());
        assertEquals("Quante volte mi alleno?", body.get("messages").get(1).get("content").asText());
    }

    @Test
    void photoRequestUsesTheVisionModelWithAJpegAndJsonMode() throws Exception {
        responseBody = """
            {"id":"x","choices":[{"index":0,"message":{"role":"assistant","content":"{\\"items\\":[]}"},"finish_reason":"stop"}]}
            """;
        String raw = model("gsk_test").replyJsonWithImage("Sistema", "Stima il pasto.", "/9j/AAAA");

        assertEquals("{\"items\":[]}", raw);
        JsonNode body = new ObjectMapper().readTree(lastBody.get());
        assertEquals("qwen/qwen3.8-27b", body.get("model").asText());
        assertEquals("json_object", body.get("response_format").get("type").asText());
        JsonNode content = body.get("messages").get(1).get("content");
        assertEquals("Stima il pasto.", content.get(0).get("text").asText());
        assertEquals("data:image/jpeg;base64,/9j/AAAA", content.get(1).get("image_url").get("url").asText());
    }

    @Test
    void withoutKeyIsNotConfiguredAndMakesNoCall() {
        assertThrows(ChatModel.NotConfiguredException.class,
            () -> model(" ").reply("s", List.of(new ChatMessage("user", "ciao"))));
        assertEquals(null, lastBody.get());
    }

    @Test
    void rateLimitCarriesRetryAfter() {
        status = 429;
        retryAfter = "7.5";
        responseBody = "{\"error\":{\"message\":\"Rate limit reached\"}}";

        ChatModel.RateLimitedException e = assertThrows(ChatModel.RateLimitedException.class,
            () -> model("gsk_test").reply("s", List.of(new ChatMessage("user", "ciao"))));
        assertEquals(8, e.retryAfterSeconds());
    }

    @Test
    void serverErrorIsUnavailable() {
        status = 503;
        responseBody = "{}";
        assertThrows(ChatModel.UnavailableException.class,
            () -> model("gsk_test").reply("s", List.of(new ChatMessage("user", "ciao"))));
    }

    @Test
    void emptyContentIsUnavailable() {
        responseBody = """
            {"choices":[{"message":{"role":"assistant","content":""},"finish_reason":"length"}]}
            """;
        ChatModel.UnavailableException e = assertThrows(ChatModel.UnavailableException.class,
            () -> model("gsk_test").reply("s", List.of(new ChatMessage("user", "ciao"))));
        assertTrue(e.getMessage().contains("length"));
    }

    @Test
    void jsonRequestUsesJsonModeAndSingleUserMessage() throws Exception {
        responseBody = """
            {"choices":[{"message":{"role":"assistant","content":"{\\"items\\":[]}"},"finish_reason":"stop"}]}
            """;

        String raw = model("gsk_test").replyJson("Stima il pasto.", "una mela");

        assertEquals("{\"items\":[]}", raw);
        JsonNode body = new ObjectMapper().readTree(lastBody.get());
        assertEquals("json_object", body.get("response_format").get("type").asText());
        assertEquals(GroqChatModel.MAX_JSON_COMPLETION_TOKENS, body.get("max_completion_tokens").asInt());
        assertEquals(2, body.get("messages").size());
        assertEquals("una mela", body.get("messages").get(1).get("content").asText());
    }
}
