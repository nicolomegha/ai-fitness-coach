package com.aifitness.auth;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.aifitness.config.ClockConfig;
import com.aifitness.privacy.ConsentService;
import com.aifitness.security.SecurityConfig;

import jakarta.servlet.http.Cookie;

@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, AttemptLimiter.class, RefreshCookie.class, ClockConfig.class})
class AuthControllerTest {

    private static final UUID USER_ID = UUID.fromString("c5418f5c-396a-4c77-aafa-7bc42607b15f");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private UserRepository users;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private SessionService sessions;

    @MockitoBean
    private AccountSecurityService security;

    @MockitoBean
    private ConsentService consents;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static User user(String email) {
        User u = new User(email, "hash");
        u.id = USER_ID;
        return u;
    }

    private static String registerBody(String email, String password, String extra) {
        return "{\"email\": \"" + email + "\", \"password\": \"" + password + "\"" + extra + "}";
    }

    @Test
    void shouldRegisterNewUserWithConsentsAndVerificationEmail() throws Exception {
        when(users.existsByEmail("test@example.com")).thenReturn(false);
        when(users.save(any(User.class))).thenAnswer(invocation -> {
            User u = invocation.getArgument(0);
            u.id = USER_ID;
            assertTrue(passwordEncoder.matches("TestPassword2026!", u.passwordHash)); // BCrypt
            return u;
        });
        when(security.sendVerification(any())).thenReturn(true);

        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(registerBody("Test@Example.com", "TestPassword2026!", ", \"healthDataConsent\": true")))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").value(USER_ID.toString()))
            .andExpect(jsonPath("$.email").value("test@example.com"))
            .andExpect(jsonPath("$.verificationSent").value(true));

        verify(consents).record(USER_ID, ConsentService.HEALTH_DATA, true);
        verify(consents).record(USER_ID, ConsentService.AI_PROCESSING, false);
        verify(security).sendVerification(any());
    }

    @Test
    void shouldRejectInvalidRegistrations() throws Exception {
        String[] bodies = {
            registerBody("test@example.com", "TestPassword2026!", ""), // senza consenso
            registerBody("test@example.com", "TestPassword2026!", ", \"healthDataConsent\": false"),
            registerBody("email-non-valida", "TestPassword2026!", ", \"healthDataConsent\": true"),
            registerBody("test@example.com", "Short123!", ", \"healthDataConsent\": true"),
            registerBody("", "TestPassword2026!", ", \"healthDataConsent\": true"),
        };
        for (String body : bodies) {
            mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        }
        verify(users, never()).save(any(User.class));
    }

    @Test
    void shouldRejectRegistrationWithExistingEmail() throws Exception {
        when(users.existsByEmail("test@example.com")).thenReturn(true);

        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(registerBody("test@example.com", "TestPassword2026!", ", \"healthDataConsent\": true")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("EMAIL_ALREADY_REGISTERED"));

        verify(users, never()).save(any(User.class));
    }

    @Test
    void loginReturnsAccessTokenAndSetsAnHttpOnlyRefreshCookie() throws Exception {
        User u = user("test@example.com");
        when(authService.authenticate("test@example.com", "TestPassword2026!")).thenReturn(Optional.of(u));
        when(sessions.open(u)).thenReturn(new SessionService.Session(u, "jwt-token", "refresh-raw", Duration.ofDays(30)));

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"test@example.com\",\"password\":\"TestPassword2026!\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(USER_ID.toString()))
            .andExpect(jsonPath("$.accessToken").value("jwt-token"))
            .andExpect(jsonPath("$.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.emailVerified").value(false))
            .andExpect(header().string(HttpHeaders.SET_COOKIE, allOf(
                containsString("formaai_refresh=refresh-raw"), containsString("HttpOnly"),
                containsString("SameSite=Strict"), containsString("Secure"), containsString("Path=/api/v1/auth"))));
    }

    @Test
    void sameErrorForUnknownEmailAndWrongPasswordThenTooManyAttempts() throws Exception {
        when(authService.authenticate(anyString(), anyString())).thenReturn(Optional.empty());
        String body = "{\"email\":\"Bersaglio@example.com\",\"password\":\"sbagliata-123\"}";

        for (int i = 0; i < AuthController.LOGIN_FAILURES_PER_EMAIL; i++) {
            mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("INVALID_CREDENTIALS"));
        }
        // Sesto tentativo (anche con la password giusta): bloccato senza verificare la password.
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"bersaglio@example.com\",\"password\":\"giusta\"}"))
            .andExpect(status().isTooManyRequests())
            .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
            .andExpect(jsonPath("$.error").value("TOO_MANY_ATTEMPTS"));
        verify(authService, never()).authenticate(eq("bersaglio@example.com"), eq("giusta"));
    }

    @Test
    void refreshRotatesTheCookieOrClearsIt() throws Exception {
        User u = user("test@example.com");
        when(sessions.refresh("old")).thenReturn(new SessionService.Session(u, "jwt-2", "new", Duration.ofDays(30)));
        when(sessions.refresh("stolen")).thenThrow(new SessionService.InvalidRefreshException());

        mockMvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie(RefreshCookie.NAME, "old")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accessToken").value("jwt-2"))
            .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("formaai_refresh=new")));

        mockMvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie(RefreshCookie.NAME, "stolen")))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.error").value("INVALID_REFRESH"))
            .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));

        mockMvc.perform(post("/api/v1/auth/logout").cookie(new Cookie(RefreshCookie.NAME, "new")))
            .andExpect(status().isNoContent())
            .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
        verify(sessions).close("new");
    }

    @Test
    void forgotPasswordAlwaysAnswersTheSameAndIsLimited() throws Exception {
        for (int i = 0; i < AuthController.MAILS_PER_EMAIL_HOUR; i++) {
            mockMvc.perform(post("/api/v1/auth/password/forgot").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"chiunque@example.com\"}"))
                .andExpect(status().isAccepted());
        }
        mockMvc.perform(post("/api/v1/auth/password/forgot").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"chiunque@example.com\"}"))
            .andExpect(status().isTooManyRequests());
        verify(security, times(AuthController.MAILS_PER_EMAIL_HOUR)).requestPasswordReset("chiunque@example.com");
    }

    @Test
    void invalidResetOrVerificationTokenIs400() throws Exception {
        doThrow(new AccountSecurityService.InvalidTokenException()).when(security).resetPassword("x", "NuovaPassword2026!");
        doThrow(new AccountSecurityService.InvalidTokenException()).when(security).verifyEmail("x");

        mockMvc.perform(post("/api/v1/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"x\",\"password\":\"NuovaPassword2026!\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("INVALID_TOKEN"));
        mockMvc.perform(post("/api/v1/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"x\",\"password\":\"corta\"}"))
            .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/auth/verify-email").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"x\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("INVALID_TOKEN"));
    }
}
