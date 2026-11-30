package com.aifitness.auth;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aifitness.security.JwtService;
import com.aifitness.security.SecurityConfig;

@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private UserRepository users;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private com.aifitness.privacy.ConsentService consents;

    @Test
    void shouldRegisterNewUser() throws Exception {

        String email = "test@example.com";
        String rawPassword = "TestPassword2026!";

        UUID userId = UUID.fromString(
                "c5418f5c-396a-4c77-aafa-7bc42607b15f"
        );

        when(users.existsByEmail(email))
                .thenReturn(false);

        when(users.save(any(User.class)))
                .thenAnswer(invocation -> {

                    User user = invocation.getArgument(0);

                    // Simula l'assegnazione dell'ID da parte di JPA
                    user.id = userId;

                    // Verifica che la password sia stata cifrata con BCrypt
                    assertTrue(
                            passwordEncoder.matches(
                                    rawPassword,
                                    user.passwordHash
                            )
                    );

                    return user;
                });

        String requestBody = """
                {
                  "email": "test@example.com",
                  "password": "TestPassword2026!",
                  "healthDataConsent": true
                }
                """;

        mockMvc.perform(
                post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)
        )
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(userId.toString()))
                .andExpect(jsonPath("$.email").value(email));

        verify(users).existsByEmail(email);
        verify(users).save(any(User.class));
        // Consenso ai dati sulla salute registrato; funzioni AI non accettate (campo assente).
        verify(consents).record(userId, com.aifitness.privacy.ConsentService.HEALTH_DATA, true);
        verify(consents).record(userId, com.aifitness.privacy.ConsentService.AI_PROCESSING, false);
    }

    @Test
    void shouldRejectRegistrationWithoutHealthDataConsent() throws Exception {
        for (String consent : new String[] {"", ", \"healthDataConsent\": false"}) {
            mockMvc.perform(
                    post("/api/v1/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\": \"test@example.com\", \"password\": \"TestPassword2026!\"" + consent + "}")
            )
                    .andExpect(status().isBadRequest());
        }
        verify(users, never()).save(any(User.class));
    }

    @Test
    void shouldRejectRegistrationWithExistingEmail() throws Exception {

        String email = "test@example.com";

        // Simula un indirizzo email già registrato
        when(users.existsByEmail(email))
                .thenReturn(true);

        String requestBody = """
            {
              "email": "test@example.com",
              "password": "TestPassword2026!",
              "healthDataConsent": true
            }
            """;

        mockMvc.perform(
                post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)
        )
                .andExpect(status().isConflict())
                .andExpect(
                        jsonPath("$.error")
                                .value("EMAIL_ALREADY_REGISTERED")
                );

        // Il controller deve verificare l'esistenza dell'email
        verify(users).existsByEmail(email);

        // Nessun nuovo utente deve essere salvato
        verify(users, never()).save(any(User.class));
    }

    @Test
    void shouldRejectInvalidEmail() throws Exception {

        String requestBody = """
            {
              "email": "email-non-valida",
              "password": "TestPassword2026!",
              "healthDataConsent": true
            }
            """;

        mockMvc.perform(
                post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)
        )
                .andExpect(status().isBadRequest());

        verify(users, never()).save(any(User.class));
    }

    @Test
    void shouldRejectPasswordTooShort() throws Exception {

        String requestBody = """
            {
              "email": "test@example.com",
              "password": "Short123!",
              "healthDataConsent": true
            }
            """;

        mockMvc.perform(
                post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)
        )
                .andExpect(status().isBadRequest());

        verify(users, never()).save(any(User.class));
    }

    @Test
    void shouldRejectBlankEmail() throws Exception {

        String requestBody = """
            {
              "email": "",
              "password": "TestPassword2026!",
              "healthDataConsent": true
            }
            """;

        mockMvc.perform(
                post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)
        )
                .andExpect(status().isBadRequest());

        verify(users, never()).save(any(User.class));
    }

    @Test
    void shouldLoginWithValidCredentials() throws Exception {

        String email = "test@example.com";
        String password = "TestPassword2026!";

        UUID userId = UUID.fromString(
                "c5418f5c-396a-4c77-aafa-7bc42607b15f"
        );

        User user = new User(
                email,
                passwordEncoder.encode(password)
        );

        user.id = userId;

        // Simula l'autenticazione riuscita
        when(authService.authenticate(email, password))
                .thenReturn(Optional.of(user));

        // Token fittizio: il servizio JWT è simulato
        String expectedToken = "test-jwt-access-token";

        when(jwtService.generateToken(user))
                .thenReturn(expectedToken);

        String requestBody = """
            {
              "email": "test@example.com",
              "password": "TestPassword2026!",
              "healthDataConsent": true
            }
            """;

        mockMvc.perform(
                post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId.toString()))
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.accessToken").value(expectedToken))
                .andExpect(jsonPath("$.tokenType").value("Bearer"));

        verify(authService).authenticate(email, password);
        verify(jwtService).generateToken(user);
    }

    @Test
    void shouldRejectLoginWithInvalidCredentials() throws Exception {

        String email = "test@example.com";
        String wrongPassword = "WrongPassword2026!";

        // Simula il rifiuto delle credenziali
        when(authService.authenticate(email, wrongPassword))
                .thenReturn(Optional.empty());

        String requestBody = """
            {
              "email": "test@example.com",
              "password": "WrongPassword2026!",
              "healthDataConsent": true
            }
            """;

        mockMvc.perform(
                post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)
        )
                .andExpect(status().isUnauthorized())
                .andExpect(
                        jsonPath("$.error")
                                .value("INVALID_CREDENTIALS")
                )
                .andExpect(
                        jsonPath("$.accessToken").doesNotExist()
                );

        // Il servizio di autenticazione deve essere interrogato
        verify(authService).authenticate(email, wrongPassword);

        // Nessun token deve essere generato
        verify(jwtService, never()).generateToken(any(User.class));
    }

    @Test
    void shouldRejectLoginWithUnknownEmail() throws Exception {

        String email = "unknown@example.com";
        String password = "TestPassword2026!";

        when(authService.authenticate(email, password))
                .thenReturn(Optional.empty());

        String requestBody = """
            {
              "email": "unknown@example.com",
              "password": "TestPassword2026!",
              "healthDataConsent": true
            }
            """;

        mockMvc.perform(
                post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)
        )
                .andExpect(status().isUnauthorized())
                .andExpect(
                        jsonPath("$.error")
                                .value("INVALID_CREDENTIALS")
                )
                .andExpect(
                        jsonPath("$.accessToken").doesNotExist()
                );

        verify(authService).authenticate(email, password);

        verify(jwtService, never())
                .generateToken(any(User.class));
    }

    @Test
    void shouldReturnSameErrorForUnknownEmailAndWrongPassword()
            throws Exception {

        String unknownEmailRequest = """
            {
              "email": "unknown@example.com",
              "password": "TestPassword2026!",
              "healthDataConsent": true
            }
            """;

        String wrongPasswordRequest = """
            {
              "email": "test@example.com",
              "password": "WrongPassword2026!",
              "healthDataConsent": true
            }
            """;

        when(authService.authenticate(
                "unknown@example.com",
                "TestPassword2026!"
        )).thenReturn(Optional.empty());

        when(authService.authenticate(
                "test@example.com",
                "WrongPassword2026!"
        )).thenReturn(Optional.empty());

        String unknownEmailResponse = mockMvc.perform(
                post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(unknownEmailRequest)
        )
                .andExpect(status().isUnauthorized())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String wrongPasswordResponse = mockMvc.perform(
                post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(wrongPasswordRequest)
        )
                .andExpect(status().isUnauthorized())
                .andReturn()
                .getResponse()
                .getContentAsString();

        // Le risposte devono essere identiche
        org.junit.jupiter.api.Assertions.assertEquals(
                unknownEmailResponse,
                wrongPasswordResponse
        );

        // Nessun JWT deve essere generato
        verify(jwtService, never())
                .generateToken(any(User.class));
    }

}
