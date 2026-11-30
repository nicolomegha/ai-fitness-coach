
package com.aifitness.users;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aifitness.security.SecurityConfig;

@WebMvcTest(UserController.class)
@Import(SecurityConfig.class)
class UserControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @org.springframework.test.context.bean.override.mockito.MockitoBean
    private com.aifitness.auth.UserRepository users;


    @Test
    void shouldRejectRequestWithoutJwt() throws Exception {

        mockMvc.perform(
                get("/api/v1/users/me")
        )
        .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldReturnCurrentUserWithValidJwt() throws Exception {

        UUID userId = UUID.fromString(
            "c5418f5c-396a-4c77-aafa-7bc42607b15f"
        );

        String email = "test@example.com";

        mockMvc.perform(
                get("/api/v1/users/me")
                    .with(jwt().jwt(token -> token
                        .subject(userId.toString())
                        .claim("email", email)
                        .claim("iss", "ai-fitness-coach")
                    ))
        )
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(userId.toString()))
        .andExpect(jsonPath("$.email").value(email));
    }
}
