package com.aifitness.targets;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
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

@WebMvcTest(TargetsController.class)
@Import(SecurityConfig.class)
class TargetsControllerSecurityTest {

    private static final UUID USER_ID = UUID.fromString("0b6c3c4e-8f0e-4a8e-9d5e-2a7f1c9b1d11");

    @Autowired private MockMvc mockMvc;
    @MockitoBean private JwtDecoder jwtDecoder;
    @MockitoBean private TargetsService service;

    private static RequestPostProcessor user() {
        return jwt().jwt(t -> t.subject(USER_ID.toString()));
    }

    @Test
    void requiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/fitness/targets")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void returnsTargets() throws Exception {
        when(service.targetsFor(USER_ID)).thenReturn(new TargetCalculator.Targets(
            30, new BigDecimal("24.7"), 1780, new BigDecimal("1.35"), 2400, -480, 1920,
            160, 201, 53, 27, 2800, 3, new BigDecimal("-0.44"), List.of(), "FORMULA", 2400, null, null));

        mockMvc.perform(get("/api/v1/fitness/targets").with(user()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.calories").value(1920))
            .andExpect(jsonPath("$.proteinG").value(160))
            .andExpect(jsonPath("$.expectedWeeklyChangeKg").value(-0.44));
    }

    @Test
    void missingProfileIs409() throws Exception {
        when(service.targetsFor(USER_ID)).thenThrow(new TargetsService.ProfileRequiredException());
        mockMvc.perform(get("/api/v1/fitness/targets").with(user()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("PROFILE_REQUIRED"));
    }

    @Test
    void incompleteProfileIs409WithMissingFields() throws Exception {
        when(service.targetsFor(USER_ID))
            .thenThrow(new TargetsService.ProfileIncompleteException(List.of("sex", "activityLevel")));
        mockMvc.perform(get("/api/v1/fitness/targets").with(user()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("PROFILE_INCOMPLETE"))
            .andExpect(jsonPath("$.missing[0]").value("sex"))
            .andExpect(jsonPath("$.missing[1]").value("activityLevel"));
    }
}
