package com.aifitness.fitness;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aifitness.security.SecurityConfig;

@WebMvcTest(FitnessProfileController.class)
@Import(SecurityConfig.class)
class FitnessProfileControllerSecurityTest {

    private static final String VALID_BODY = """
            {
              "heightCm": 180,
              "weightKg": 75.5,
              "birthDate": "1995-05-10",
              "fitnessGoal": "MUSCLE_GAIN",
              "experienceLevel": "BEGINNER",
              "trainingDaysPerWeek": 3,
              "sex": "FEMALE",
              "activityLevel": "LIGHT"
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private FitnessProfileService service;

    @Test
    void shouldRejectRequestWithoutJwt() throws Exception {

        mockMvc.perform(
                put("/api/v1/fitness/profile")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_BODY)
        )
        .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldAllowAuthenticatedUserToSaveProfile() throws Exception {

        UUID userId = UUID.fromString(
            "c5418f5c-396a-4c77-aafa-7bc42607b15f"
        );

        mockMvc.perform(
                put("/api/v1/fitness/profile")
                    .with(jwt().jwt(token -> token
                        .subject(userId.toString())
                        .claim("iss", "ai-fitness-coach")
                    ))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_BODY)
        )
        .andExpect(status().isOk());

        verify(service).saveProfile(eq(userId), any(FitnessProfileRequest.class));
    }

    @Test
    void shouldRejectMinor() throws Exception {

        String minorBirthDate = LocalDate.now().minusYears(17).toString();

        mockMvc.perform(
                put("/api/v1/fitness/profile")
                    .with(jwt().jwt(token -> token.subject(UUID.randomUUID().toString())))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_BODY.replace("1995-05-10", minorBirthDate))
        )
        .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void shouldRejectGetWithoutJwt() throws Exception {

        mockMvc.perform(get("/api/v1/fitness/profile"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldReturnProfileOfAuthenticatedUser() throws Exception {

        UUID userId = UUID.fromString(
            "c5418f5c-396a-4c77-aafa-7bc42607b15f"
        );

        FitnessProfileResponse profile = new FitnessProfileResponse(
            UUID.randomUUID(), 180, new BigDecimal("75.50"), LocalDate.of(1995, 5, 10),
            "MUSCLE_GAIN", "BEGINNER", 3, "FEMALE", "LIGHT", Instant.now(), Instant.now()
        );

        when(service.findProfile(userId)).thenReturn(Optional.of(profile));

        mockMvc.perform(
                get("/api/v1/fitness/profile")
                    .with(jwt().jwt(token -> token.subject(userId.toString())))
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.heightCm").value(180))
        .andExpect(jsonPath("$.fitnessGoal").value("MUSCLE_GAIN"));
    }

    @Test
    void shouldReturnNotFoundWhenProfileIsMissing() throws Exception {

        UUID userId = UUID.randomUUID();

        when(service.findProfile(userId)).thenReturn(Optional.empty());

        mockMvc.perform(
                get("/api/v1/fitness/profile")
                    .with(jwt().jwt(token -> token.subject(userId.toString())))
        )
        .andExpect(status().isNotFound());
    }
}
