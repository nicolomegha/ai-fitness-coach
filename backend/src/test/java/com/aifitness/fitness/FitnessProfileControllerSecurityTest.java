package com.aifitness.fitness;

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
              "trainingDaysPerWeek": 3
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
}
