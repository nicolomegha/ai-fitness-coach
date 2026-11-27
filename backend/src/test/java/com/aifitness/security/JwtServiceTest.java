package com.aifitness.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.SecretKey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;

import com.aifitness.auth.User;

class JwtServiceTest {

    private JwtService jwtService;
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void setUp() {

        JwtConfig jwtConfig = new JwtConfig();

        // Chiave locale utilizzata esclusivamente nei test
        String testSecret = Base64.getEncoder()
                .encodeToString(
                        "12345678901234567890123456789012"
                                .getBytes(
                                        java.nio.charset.StandardCharsets.UTF_8
                                )
                );

        SecretKey secretKey
                = jwtConfig.jwtSecretKey(testSecret);

        JwtEncoder jwtEncoder
                = jwtConfig.jwtEncoder(secretKey);

        jwtDecoder = jwtConfig.jwtDecoder(
                secretKey,
                "ai-fitness-coach"
        );

        jwtService = new JwtService(
                jwtEncoder,
                60,
                "ai-fitness-coach"
        );
    }

    @Test
    void shouldGenerateJwtWithCorrectClaims() {

        UUID userId = UUID.fromString(
                "c5418f5c-396a-4c77-aafa-7bc42607b15f"
        );

        User user = new User(
                "test@example.com",
                "unused-password-hash"
        );

        user.id = userId;

        Instant beforeGeneration = Instant.now();

        String token = jwtService.generateToken(user);

        Instant afterGeneration = Instant.now();

        // Verifica che il token sia stato generato
        assertNotNull(token);
        assertFalse(token.isBlank());

        // Decodifica e verifica realmente la firma JWT
        Jwt decodedJwt = jwtDecoder.decode(token);

        // Identificativo utente
        assertEquals(
                userId.toString(),
                decodedJwt.getSubject()
        );

        // Email
        assertEquals(
                "test@example.com",
                decodedJwt.getClaimAsString("email")
        );

        // Emittente
        assertEquals(
                "ai-fitness-coach",
                decodedJwt.getClaimAsString("iss")
        );

        // Date di emissione e scadenza
        Instant issuedAt = decodedJwt.getIssuedAt();
        Instant expiresAt = decodedJwt.getExpiresAt();

        assertNotNull(issuedAt);
        assertNotNull(expiresAt);

        // Tolleranza di un secondo per la precisione temporale
        assertFalse(
                issuedAt.isBefore(
                        beforeGeneration.minusSeconds(1)
                )
        );

        assertFalse(
                issuedAt.isAfter(
                        afterGeneration.plusSeconds(1)
                )
        );

        // Durata prevista: 60 minuti
        assertEquals(
                Duration.ofMinutes(60),
                Duration.between(issuedAt, expiresAt)
        );

        // Algoritmo di firma
        assertEquals(
                "HS256",
                decodedJwt.getHeaders().get("alg")
        );
    }

    @Test
    void shouldRejectZeroTokenDuration() {

        JwtEncoder jwtEncoder
                = org.mockito.Mockito.mock(JwtEncoder.class);

        IllegalArgumentException exception
                = assertThrows(
                        IllegalArgumentException.class,
                        () -> new JwtService(
                                jwtEncoder,
                                0,
                                "ai-fitness-coach"
                        )
                );

        assertEquals(
                "La durata del JWT deve essere positiva",
                exception.getMessage()
        );
    }

    @Test
    void shouldRejectNegativeTokenDuration() {

        JwtEncoder jwtEncoder
                = org.mockito.Mockito.mock(JwtEncoder.class);

        IllegalArgumentException exception
                = assertThrows(
                        IllegalArgumentException.class,
                        () -> new JwtService(
                                jwtEncoder,
                                -30,
                                "ai-fitness-coach"
                        )
                );

        assertEquals(
                "La durata del JWT deve essere positiva",
                exception.getMessage()
        );
    }

    @Test
    void shouldRejectBlankJwtIssuer() {

        JwtEncoder jwtEncoder
                = org.mockito.Mockito.mock(JwtEncoder.class);

        IllegalArgumentException exception
                = assertThrows(
                        IllegalArgumentException.class,
                        () -> new JwtService(
                                jwtEncoder,
                                60,
                                "   "
                        )
                );

        assertEquals(
                "L'emittente JWT non può essere vuoto",
                exception.getMessage()
        );
    }

}
