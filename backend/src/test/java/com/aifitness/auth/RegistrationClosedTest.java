package com.aifitness.auth;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.aifitness.config.ClockConfig;
import com.aifitness.privacy.ConsentService;
import com.aifitness.security.SecurityConfig;

/** Istanza personale con REGISTRATION_OPEN=false: nessuna nuova iscrizione, l'accesso resta possibile. */
@WebMvcTest(value = AuthController.class, properties = "app.auth.registration-open=false")
@Import({SecurityConfig.class, AttemptLimiter.class, RefreshCookie.class, ClockConfig.class})
class RegistrationClosedTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private UserRepository users;
    @MockitoBean private AuthService authService;
    @MockitoBean private SessionService sessions;
    @MockitoBean private AccountSecurityService security;
    @MockitoBean private ConsentService consents;
    @MockitoBean private JwtDecoder jwtDecoder;

    @Test
    void registrationIsRefusedWithoutTouchingTheDatabase() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"nuovo@example.com\",\"password\":\"TestPassword2026!\",\"healthDataConsent\":true}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.error").value("REGISTRATION_CLOSED"));
        verify(users, never()).save(any());
        verify(security, never()).sendVerification(any());
    }
}
