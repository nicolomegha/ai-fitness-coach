package com.aifitness.nutrition;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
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

import com.aifitness.chat.ChatModel;
import com.aifitness.chat.DailyQuota;
import com.aifitness.security.SecurityConfig;

@WebMvcTest(NutritionController.class)
@Import(SecurityConfig.class)
class NutritionControllerSecurityTest {

    private static final UUID USER_ID = UUID.fromString("5d3c2a1b-0f9e-4d8c-b7a6-112233445566");

    @Autowired private MockMvc mockMvc;
    @MockitoBean private JwtDecoder jwtDecoder;
    @MockitoBean private NutritionService service;
    @MockitoBean private MealEstimateService estimates;

    private static RequestPostProcessor user() {
        return jwt().jwt(t -> t.subject(USER_ID.toString()));
    }

    private static final String VALID_ENTRY = """
        {"eatenOn":"2026-11-27","meal":"LUNCH","name":"Pasta","grams":80,"kcal":282.4,
         "proteinG":10,"carbsG":56.8,"fatG":1.2,"fiberG":2.4,"source":"BASE"}
        """;

    @Test
    void everyEndpointRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/nutrition/day")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/nutrition/history")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/nutrition/foods/search?q=pasta")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/nutrition/foods/products/12345678")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/nutrition/entries").contentType(MediaType.APPLICATION_JSON).content(VALID_ENTRY))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/nutrition/estimate").contentType(MediaType.APPLICATION_JSON)
            .content("{\"description\":\"una mela\"}")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service, estimates);
    }

    @Test
    void entryValidation() throws Exception {
        String[] invalid = {
            VALID_ENTRY.replace("\"LUNCH\"", "\"BRUNCH\""),
            VALID_ENTRY.replace("\"name\":\"Pasta\"", "\"name\":\" \""),
            VALID_ENTRY.replace("\"kcal\":282.4", "\"kcal\":-1"),
            VALID_ENTRY.replace("\"grams\":80", "\"grams\":0"),
            VALID_ENTRY.replace("\"kcal\":282.4", "\"kcal\":282.45"),
            VALID_ENTRY.replace("\"BASE\"", "\"OTHER\""),
            VALID_ENTRY.replace("\"proteinG\":10,", ""),
        };
        for (String body : invalid) {
            mockMvc.perform(post("/api/v1/nutrition/entries").with(user())
                    .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test
    void futureDateIs400WithCode() throws Exception {
        when(service.add(eq(USER_ID), any())).thenThrow(new NutritionService.FutureDateException());
        mockMvc.perform(post("/api/v1/nutrition/entries").with(user())
                .contentType(MediaType.APPLICATION_JSON).content(VALID_ENTRY))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("FUTURE_DATE"));
    }

    @Test
    void queryParametersAreChecked() throws Exception {
        mockMvc.perform(get("/api/v1/nutrition/foods/search?q=a").with(user())).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/nutrition/foods/search?q=" + "x".repeat(61)).with(user()))
            .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/nutrition/foods/products/abc").with(user())).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/nutrition/history?days=3").with(user())).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/nutrition/history?days=91").with(user())).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/nutrition/day?date=ieri").with(user())).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void dayWithoutDateUsesToday() throws Exception {
        LocalDate today = LocalDate.of(2026, 11, 27);
        when(service.today()).thenReturn(today);
        when(service.day(USER_ID, today)).thenReturn(new NutritionDtos.DayResponse(today, List.of(),
            NutritionDtos.Totals.of(List.of()), null));
        mockMvc.perform(get("/api/v1/nutrition/day").with(user()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.date").value("2026-11-27"))
            .andExpect(jsonPath("$.totals.kcal").value(0.0));
    }

    @Test
    void unknownEntryIs404() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.delete(USER_ID, id)).thenReturn(false);
        mockMvc.perform(delete("/api/v1/nutrition/entries/" + id).with(user())).andExpect(status().isNotFound());
    }

    @Test
    void productsServiceDownIs502() throws Exception {
        when(service.product("12345678")).thenThrow(new OpenFoodFactsClient.UnavailableException(null));
        mockMvc.perform(get("/api/v1/nutrition/foods/products/12345678").with(user()))
            .andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.error").value("FOODS_UNAVAILABLE"));
    }

    @Test
    void estimateErrorsHaveReadableCodes() throws Exception {
        var request = post("/api/v1/nutrition/estimate").with(user()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"description\":\"una mela\"}");

        when(estimates.estimate(eq(USER_ID), anyString())).thenThrow(new ChatModel.NotConfiguredException());
        mockMvc.perform(request).andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.error").value("AI_NOT_CONFIGURED"));

        when(estimates.estimate(eq(USER_ID), anyString())).thenThrow(new DailyQuota.LimitReachedException(3600));
        mockMvc.perform(request).andExpect(status().isTooManyRequests())
            .andExpect(header().string("Retry-After", "3600"))
            .andExpect(jsonPath("$.error").value("ESTIMATE_DAILY_LIMIT"));

        when(estimates.estimate(eq(USER_ID), anyString())).thenThrow(new ChatModel.RateLimitedException(9));
        mockMvc.perform(request).andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.error").value("AI_RATE_LIMITED"));

        when(estimates.estimate(eq(USER_ID), anyString())).thenThrow(new ChatModel.UnavailableException("x", null));
        mockMvc.perform(request).andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.error").value("AI_UNAVAILABLE"));

        mockMvc.perform(post("/api/v1/nutrition/estimate").with(user()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"description\":\"ab\"}")).andExpect(status().isBadRequest());
    }
}
