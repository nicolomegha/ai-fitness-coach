package com.aifitness.security;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import javax.crypto.SecretKey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.Test;

class JwtConfigTest {

    private final JwtConfig jwtConfig = new JwtConfig();

    @Test
    void shouldRejectSecretShorterThan32Bytes() {

        String shortSecret = Base64.getEncoder()
                .encodeToString(
                        "1234567890123456"
                                .getBytes(StandardCharsets.UTF_8)
                );

        IllegalArgumentException exception
                = assertThrows(
                        IllegalArgumentException.class,
                        () -> jwtConfig.jwtSecretKey(shortSecret)
                );

        assertEquals(
                "JWT_SECRET deve contenere almeno 32 byte",
                exception.getMessage()
        );
    }

    @Test
    void shouldReject31ByteSecret() {

        String secret31Bytes = Base64.getEncoder()
                .encodeToString(
                        "1234567890123456789012345678901"
                                .getBytes(StandardCharsets.UTF_8)
                );

        IllegalArgumentException exception
                = assertThrows(
                        IllegalArgumentException.class,
                        () -> jwtConfig.jwtSecretKey(secret31Bytes)
                );

        assertEquals(
                "JWT_SECRET deve contenere almeno 32 byte",
                exception.getMessage()
        );
    }

    @Test
    void shouldAccept32ByteSecret() {

        String validSecret = Base64.getEncoder()
                .encodeToString(
                        "12345678901234567890123456789012"
                                .getBytes(StandardCharsets.UTF_8)
                );

        SecretKey secretKey
                = jwtConfig.jwtSecretKey(validSecret);

        assertNotNull(secretKey);

        assertEquals(
                32,
                secretKey.getEncoded().length
        );

        assertEquals(
                "HmacSHA256",
                secretKey.getAlgorithm()
        );
    }

    @Test
    void shouldRejectInvalidBase64Secret() {

        String invalidSecret = "!!!NOT_VALID_BASE64!!!";

        IllegalArgumentException exception
                = assertThrows(
                        IllegalArgumentException.class,
                        () -> jwtConfig.jwtSecretKey(invalidSecret)
                );

        assertNotNull(exception.getMessage());
    }

    @Test
    void shouldRejectNullJwtIssuer() {

        String validSecret = Base64.getEncoder()
                .encodeToString(
                        "12345678901234567890123456789012"
                                .getBytes(StandardCharsets.UTF_8)
                );

        SecretKey secretKey
                = jwtConfig.jwtSecretKey(validSecret);

        IllegalArgumentException exception
                = assertThrows(
                        IllegalArgumentException.class,
                        () -> jwtConfig.jwtDecoder(
                                secretKey,
                                null
                        )
                );

        assertEquals(
                "L'emittente JWT non può essere vuoto",
                exception.getMessage()
        );
    }

    @Test
    void shouldRejectBlankJwtIssuer() {

        String validSecret = Base64.getEncoder()
                .encodeToString(
                        "12345678901234567890123456789012"
                                .getBytes(StandardCharsets.UTF_8)
                );

        SecretKey secretKey
                = jwtConfig.jwtSecretKey(validSecret);

        IllegalArgumentException exception
                = assertThrows(
                        IllegalArgumentException.class,
                        () -> jwtConfig.jwtDecoder(
                                secretKey,
                                "   "
                        )
                );

        assertEquals(
                "L'emittente JWT non può essere vuoto",
                exception.getMessage()
        );
    }

}
