
package com.aifitness.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(
    controllers = PublicEndpointsSecurityTest.TestAuthController.class
)
@Import({
    SecurityConfig.class,
    PublicEndpointsSecurityTest.TestAuthController.class
})
class PublicEndpointsSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @RestController
    @RequestMapping("/api/v1/auth")
    static class TestAuthController {

        @PostMapping("/register")
        ResponseEntity<Void> register() {
            return ResponseEntity.ok().build();
        }

        @PostMapping("/login")
        ResponseEntity<Void> login() {
            return ResponseEntity.ok().build();
        }
    }

    @Test
    void shouldAllowRegistrationWithoutJwt() throws Exception {

        mockMvc.perform(
                post("/api/v1/auth/register")
        )
        .andExpect(status().isOk());
    }

    // Se /error fosse bloccato, ogni errore reale (es. 400 di validazione) diventerebbe 403.
    @Test
    void shouldNotBlockErrorPage() throws Exception {

        mockMvc.perform(
                get("/error")
        )
        .andExpect(result -> assertNotEquals(403, result.getResponse().getStatus()))
        .andExpect(result -> assertNotEquals(401, result.getResponse().getStatus()));
    }

    @Test
    void shouldAllowLoginWithoutJwt() throws Exception {

        mockMvc.perform(
                post("/api/v1/auth/login")
        )
        .andExpect(status().isOk());
    }
}
