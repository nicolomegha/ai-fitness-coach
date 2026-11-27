package com.aifitness.auth;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceTest {

    private UserRepository users;
    private PasswordEncoder passwordEncoder;
    private AuthService authService;

    @BeforeEach
    void setUp() {

        // Repository simulato
        users = mock(UserRepository.class);

        // BCrypt reale
        passwordEncoder = new BCryptPasswordEncoder();

        // Servizio reale da testare
        authService = new AuthService(
                users,
                passwordEncoder
        );
    }

    @Test
    void shouldAuthenticateWithCorrectPassword() {

        String email = "test@example.com";
        String password = "TestPassword2026!";

        String passwordHash
                = passwordEncoder.encode(password);

        User user = new User(
                email,
                passwordHash
        );

        when(users.findByEmail(email))
                .thenReturn(Optional.of(user));

        Optional<User> result
                = authService.authenticate(email, password);

        assertTrue(result.isPresent());

        assertEquals(
                email,
                result.get().email
        );

        verify(users).findByEmail(email);
    }

    @Test
    void shouldRejectIncorrectPassword() {

        String email = "test@example.com";

        String correctPassword = "TestPassword2026!";
        String wrongPassword = "WrongPassword2026!";

        User user = new User(
                email,
                passwordEncoder.encode(correctPassword)
        );

        when(users.findByEmail(email))
                .thenReturn(Optional.of(user));

        Optional<User> result
                = authService.authenticate(
                        email,
                        wrongPassword
                );

        assertTrue(result.isEmpty());

        verify(users).findByEmail(email);
    }

    @Test
    void shouldRejectUnknownEmail() {

        String email = "unknown@example.com";
        String password = "TestPassword2026!";

        when(users.findByEmail(email))
                .thenReturn(Optional.empty());

        Optional<User> result
                = authService.authenticate(
                        email,
                        password
                );

        assertTrue(result.isEmpty());

        verify(users).findByEmail(email);
    }

    @Test
    void shouldNormalizeEmailBeforeAuthentication() {

        String storedEmail = "test@example.com";
        String inputEmail = "  TEST@EXAMPLE.COM  ";
        String password = "TestPassword2026!";

        User user = new User(
                storedEmail,
                passwordEncoder.encode(password)
        );

        // Il repository deve ricevere l'email normalizzata
        when(users.findByEmail(storedEmail))
                .thenReturn(Optional.of(user));

        Optional<User> result
                = authService.authenticate(
                        inputEmail,
                        password
                );

        // L'autenticazione deve riuscire
        assertTrue(result.isPresent());

        assertEquals(
                storedEmail,
                result.get().email
        );

        // Verifica che la ricerca utilizzi l'email normalizzata
        verify(users).findByEmail(storedEmail);

        // L'email originale non deve essere utilizzata
        verify(users, never()).findByEmail(inputEmail);
    }

    @Test
    void shouldRejectNullEmail() {

        String password = "TestPassword2026!";

        Optional<User> result
                = authService.authenticate(null, password);

        assertTrue(result.isEmpty());

        // Nessuna interrogazione al database
        verifyNoInteractions(users);
    }

    @Test
    void shouldRejectNullPassword() {

        String email = "test@example.com";

        Optional<User> result
                = authService.authenticate(email, null);

        assertTrue(result.isEmpty());

        // Nessuna interrogazione al database
        verifyNoInteractions(users);
    }

    @Test
    void shouldRejectNullEmailAndPassword() {

        Optional<User> result
                = authService.authenticate(null, null);

        assertTrue(result.isEmpty());

        // Nessuna interrogazione al database
        verifyNoInteractions(users);
    }

}
