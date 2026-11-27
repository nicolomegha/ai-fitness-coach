package com.aifitness.coach;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.aifitness.security.SecurityConfig;

@WebMvcTest(CoachController.class)
@Import(SecurityConfig.class)
class CoachControllerSecurityTest {

    private static final UUID USER_ID = UUID.fromString("c5418f5c-396a-4c77-aafa-7bc42607b15f");

    @Autowired private MockMvc mockMvc;
    @MockitoBean private JwtDecoder jwtDecoder;
    @MockitoBean private CoachService service;

    private static RequestPostProcessor user() {
        return jwt().jwt(t -> t.subject(USER_ID.toString()));
    }

    @Test
    void requiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/coach/advice/latest")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/coach/advice")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void returnsGeneratedAdvice() throws Exception {
        when(service.generate(USER_ID)).thenReturn(new CoachAdviceResponse(
            UUID.randomUUID(), Instant.now(), "claude-opus-5-5",
            new CoachAdvice("Ottimo lavoro.", List.of("a"), List.of(new CoachAdvice.Suggestion("t", "d")), ""),
            Instant.now().plusSeconds(600)));

        mockMvc.perform(post("/api/v1/coach/advice").with(user()))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.advice.summary").value("Ottimo lavoro."))
            .andExpect(jsonPath("$.advice.suggestions[0].title").value("t"));
    }

    @Test
    void latestIs404WhenNoAdviceYet() throws Exception {
        when(service.latest(USER_ID)).thenReturn(Optional.empty());
        mockMvc.perform(get("/api/v1/coach/advice/latest").with(user())).andExpect(status().isNotFound());
    }

    @Test
    void mapsErrorsToReadableCodes() throws Exception {
        when(service.generate(USER_ID)).thenThrow(new CoachClient.NotConfiguredException());
        mockMvc.perform(post("/api/v1/coach/advice").with(user()))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.error").value("COACH_NOT_CONFIGURED"));
    }

    @Test
    void profileRequiredIs409() throws Exception {
        when(service.generate(USER_ID)).thenThrow(new CoachService.ProfileRequiredException());
        mockMvc.perform(post("/api/v1/coach/advice").with(user()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("PROFILE_REQUIRED"));
    }

    @Test
    void cooldownIs429WithRetryAfter() throws Exception {
        when(service.generate(USER_ID)).thenThrow(new CoachService.CooldownException(120));
        mockMvc.perform(post("/api/v1/coach/advice").with(user()))
            .andExpect(status().isTooManyRequests())
            .andExpect(header().string("Retry-After", "120"))
            .andExpect(jsonPath("$.retryAfterSeconds").value(120));
    }

    @Test
    void providerFailureIs502() throws Exception {
        when(service.generate(USER_ID)).thenThrow(new CoachClient.UnavailableException("down", null));
        mockMvc.perform(post("/api/v1/coach/advice").with(user()))
            .andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.error").value("COACH_UNAVAILABLE"));
    }
}
