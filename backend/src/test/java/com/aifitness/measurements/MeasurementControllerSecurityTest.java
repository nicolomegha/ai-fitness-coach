package com.aifitness.measurements;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.aifitness.security.SecurityConfig;

@WebMvcTest(MeasurementController.class)
@Import(SecurityConfig.class)
class MeasurementControllerSecurityTest {

    private static final UUID USER_ID = UUID.fromString("c5418f5c-396a-4c77-aafa-7bc42607b15f");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private MeasurementService service;

    private static RequestPostProcessor user() {
        return jwt().jwt(token -> token.subject(USER_ID.toString()));
    }

    @Test
    void rejectsAllEndpointsWithoutJwt() throws Exception {
        mockMvc.perform(get("/api/v1/measurements")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/measurements/trend")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/measurements").contentType(MediaType.APPLICATION_JSON).content("{\"weightKg\":76}"))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/measurements/" + UUID.randomUUID())).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void createsMeasurementForAuthenticatedUser() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.create(eq(USER_ID), any(MeasurementRequest.class))).thenReturn(
            new MeasurementResponse(id, Instant.now(), new BigDecimal("76.20"), null, null, null, Instant.now())
        );

        mockMvc.perform(
                post("/api/v1/measurements").with(user())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"weightKg\":76.2}")
        )
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/v1/measurements/" + id))
        .andExpect(jsonPath("$.weightKg").value(76.2));
    }

    @Test
    void rejectsEmptyMeasurement() throws Exception {
        mockMvc.perform(
                post("/api/v1/measurements").with(user())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"measuredAt\":\"2026-11-20T08:00:00Z\"}")
        )
        .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void rejectsOutOfRangeValues() throws Exception {
        mockMvc.perform(
                post("/api/v1/measurements").with(user())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"weightKg\":10,\"waistCm\":400}")
        )
        .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void listsWithDefaultLimit() throws Exception {
        when(service.list(USER_ID, 100)).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/measurements").with(user()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray());

        verify(service).list(USER_ID, 100);
    }

    @Test
    void rejectsLimitOutOfRange() throws Exception {
        mockMvc.perform(get("/api/v1/measurements").param("limit", "1000").with(user()))
            .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void returnsTrendWithDefaultPeriod() throws Exception {
        when(service.trend(USER_ID, 30)).thenReturn(
            new MeasurementTrendResponse(30, Instant.now(), null, null, null, null)
        );

        mockMvc.perform(get("/api/v1/measurements/trend").with(user()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.days").value(30));
    }

    @Test
    void rejectsTrendPeriodOutOfRange() throws Exception {
        mockMvc.perform(get("/api/v1/measurements/trend").param("days", "3").with(user()))
            .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void deletesOwnMeasurement() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(delete("/api/v1/measurements/" + id).with(user()))
            .andExpect(status().isNoContent());

        verify(service).delete(USER_ID, id);
    }
}
