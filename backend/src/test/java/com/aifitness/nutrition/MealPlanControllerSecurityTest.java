package com.aifitness.nutrition;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

@WebMvcTest(MealPlanController.class)
@Import(SecurityConfig.class)
class MealPlanControllerSecurityTest {

    private static final UUID USER_ID = UUID.fromString("7f6e5d4c-3b2a-4190-8f7e-6d5c4b3a2910");

    @Autowired private MockMvc mockMvc;
    @MockitoBean private JwtDecoder jwtDecoder;
    @MockitoBean private MealPlanService service;
    @MockitoBean private MealPlanEditor editor;
    @MockitoBean private ShoppingListService shopping;

    private static RequestPostProcessor user() {
        return jwt().jwt(t -> t.subject(USER_ID.toString()));
    }

    @Test
    void requiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/nutrition/plan")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/nutrition/plan")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/nutrition/plan/apply").contentType(MediaType.APPLICATION_JSON)
            .content("{\"day\":1,\"meal\":0,\"eatenOn\":\"2026-11-30\"}")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void errorsHaveReadableCodes() throws Exception {
        var generate = post("/api/v1/nutrition/plan").with(user());

        doThrow(new MealPlanService.ProfileRequiredException()).when(service).generate(USER_ID);
        mockMvc.perform(generate).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("PROFILE_REQUIRED"));

        doThrow(new MealPlanService.ProfileIncompleteException()).when(service).generate(USER_ID);
        mockMvc.perform(generate).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("PROFILE_INCOMPLETE"));

        doThrow(new DailyQuota.LimitReachedException(900)).when(service).generate(USER_ID);
        mockMvc.perform(generate).andExpect(status().isTooManyRequests())
            .andExpect(header().string("Retry-After", "900"))
            .andExpect(jsonPath("$.error").value("MEAL_PLAN_DAILY_LIMIT"));

        doThrow(new ChatModel.UnavailableException("x", null)).when(service).generate(USER_ID);
        mockMvc.perform(generate).andExpect(status().isBadGateway()).andExpect(jsonPath("$.error").value("AI_UNAVAILABLE"));

        var apply = post("/api/v1/nutrition/plan/apply").with(user()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"day\":9,\"meal\":0,\"eatenOn\":\"2026-11-30\"}");
        doThrow(new MealPlanService.PlanNotFoundException()).when(service).apply(eq(USER_ID), any());
        mockMvc.perform(apply).andExpect(status().isNotFound()).andExpect(jsonPath("$.error").value("PLAN_NOT_FOUND"));

        doThrow(new NutritionService.FutureDateException()).when(service).apply(eq(USER_ID), any());
        mockMvc.perform(apply).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("FUTURE_DATE"));
    }

    @Test
    void swapEndpointsRequireAuthenticationAndMapErrors() throws Exception {
        mockMvc.perform(get("/api/v1/nutrition/plan/alternatives?day=1&meal=0&item=0")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/nutrition/plan/swap").contentType(MediaType.APPLICATION_JSON)
            .content("{\"from\":\"A\",\"to\":\"B\",\"day\":1}")).andExpect(status().isUnauthorized());
        verifyNoInteractions(editor);

        var swap = post("/api/v1/nutrition/plan/swap").with(user()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"from\":\"Salmone fresco\",\"to\":\"Mozzarella\",\"day\":1,\"meal\":\"LUNCH\"}");
        doThrow(new MealPlanEditor.InvalidSwapException()).when(editor).swap(eq(USER_ID), any());
        mockMvc.perform(swap).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("INVALID_SWAP"));

        doThrow(new MealPlanEditor.FoodNotInPlanException()).when(editor).swap(eq(USER_ID), any());
        mockMvc.perform(swap).andExpect(status().isNotFound()).andExpect(jsonPath("$.error").value("FOOD_NOT_IN_PLAN"));
    }
}
