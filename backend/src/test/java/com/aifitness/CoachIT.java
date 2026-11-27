package com.aifitness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.aifitness.coach.CoachAdvice;
import com.aifitness.coach.CoachClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Coach end-to-end su PostgreSQL reale, con il modello sostituito da un finto CoachClient:
 * nessuna chiamata a pagamento, ma salvataggio, rilettura, intervallo minimo e dati inviati sono veri.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CoachIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        registry.add("app.jwt.secret", () -> Base64.getEncoder().encodeToString(key));
    }

    @MockitoBean
    private CoachClient coach;

    @Autowired private TestRestTemplate http;
    @Autowired private ObjectMapper json;

    @Test
    void generatesStoresAndRateLimitsAdvice() throws Exception {
        when(coach.generate(anyString())).thenReturn(new CoachClient.Result(
            new CoachAdvice(
                "Il peso scende con regolarità.",
                List.of("−1,4 kg nelle ultime settimane."),
                List.of(new CoachAdvice.Suggestion("Proteine a ogni pasto", "Aiutano a mantenere la massa muscolare.")),
                ""),
            "claude-opus-5-5"));

        String token = newUserToken();
        call(HttpMethod.PUT, "/api/v1/fitness/profile", Map.of(
            "heightCm", 180, "weightKg", new BigDecimal("80.00"), "birthDate", "1995-05-10",
            "fitnessGoal", "WEIGHT_LOSS", "experienceLevel", "INTERMEDIATE", "trainingDaysPerWeek", 3), token);
        call(HttpMethod.POST, "/api/v1/measurements", Map.of("weightKg", 78.6, "waistCm", 88), token);

        ResponseEntity<String> created = call(HttpMethod.POST, "/api/v1/coach/advice", null, token);
        assertEquals(201, created.getStatusCode().value());
        assertEquals("Il peso scende con regolarità.", body(created).get("advice").get("summary").asText());

        // Al modello arrivano profilo e misurazioni dal database, come testo.
        ArgumentCaptor<String> sent = ArgumentCaptor.forClass(String.class);
        verify(coach).generate(sent.capture());
        assertTrue(sent.getValue().contains("obiettivo: perdere peso"), sent.getValue());
        assertTrue(sent.getValue().contains("| 78.6 | 88 |"), sent.getValue());

        // Il consiglio è salvato e si rilegge senza rigenerarlo.
        JsonNode latest = body(call(HttpMethod.GET, "/api/v1/coach/advice/latest", null, token));
        assertEquals("Proteine a ogni pasto", latest.get("advice").get("suggestions").get(0).get("title").asText());

        // Subito dopo: intervallo minimo, nessuna nuova chiamata al modello.
        ResponseEntity<String> again = call(HttpMethod.POST, "/api/v1/coach/advice", null, token);
        assertEquals(429, again.getStatusCode().value());
        assertTrue(Long.parseLong(again.getHeaders().getFirst("Retry-After")) > 0);
        verify(coach, times(1)).generate(anyString());
    }

    @Test
    void providerFailureIsReportedAndNothingIsStored() throws Exception {
        when(coach.generate(anyString())).thenThrow(new CoachClient.UnavailableException("down", null));
        String token = newUserToken();
        call(HttpMethod.PUT, "/api/v1/fitness/profile", Map.of(
            "heightCm", 170, "weightKg", new BigDecimal("65.00"), "birthDate", "1990-01-01",
            "fitnessGoal", "MAINTENANCE", "experienceLevel", "BEGINNER", "trainingDaysPerWeek", 2), token);

        ResponseEntity<String> res = call(HttpMethod.POST, "/api/v1/coach/advice", null, token);
        assertEquals(502, res.getStatusCode().value());
        assertEquals("COACH_UNAVAILABLE", body(res).get("error").asText());
        assertEquals(404, call(HttpMethod.GET, "/api/v1/coach/advice/latest", null, token).getStatusCode().value());
    }

    private String newUserToken() throws Exception {
        String email = "coach-" + UUID.randomUUID() + "@example.test";
        Map<String, String> creds = Map.of("email", email, "password", "UnaPasswordLunga123!");
        call(HttpMethod.POST, "/api/v1/auth/register", creds, null);
        return body(call(HttpMethod.POST, "/api/v1/auth/login", creds, null)).get("accessToken").asText();
    }

    private ResponseEntity<String> call(HttpMethod method, String path, Object body, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) headers.setBearerAuth(token);
        return http.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    private JsonNode body(ResponseEntity<String> res) throws Exception {
        return json.readTree(res.getBody());
    }
}
