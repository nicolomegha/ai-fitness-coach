
package com.aifitness.security;

import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.SecretKey;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;

class JwtDecoderSecurityTest {

    private JwtEncoder jwtEncoder;
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void setUp() {

        JwtConfig config = new JwtConfig();

        // Chiave esclusiva dei test: 32 byte
        byte[] keyBytes = new byte[32];

        for (int i = 0; i < keyBytes.length; i++) {
            keyBytes[i] = (byte) (i + 1);
        }

        String testSecret = Base64.getEncoder()
                .encodeToString(keyBytes);

        SecretKey secretKey = config.jwtSecretKey(testSecret);

        jwtEncoder = config.jwtEncoder(secretKey);

        jwtDecoder = config.jwtDecoder(
                secretKey,
                "ai-fitness-coach"
        );
    }

    private String generateValidToken() {

        Instant now = Instant.now();

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("ai-fitness-coach")
                .subject(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(3600))
                .claim("email", "test@example.com")
                .build();

        JwsHeader header = JwsHeader
                .with(MacAlgorithm.HS256)
                .type("JWT")
                .build();

        return jwtEncoder.encode(
                JwtEncoderParameters.from(header, claims)
        ).getTokenValue();
    }

    @Test
void shouldAcceptJwtWithValidSignature() {

    String validToken = generateValidToken();

    var decodedJwt = assertDoesNotThrow(
            () -> jwtDecoder.decode(validToken)
    );

    assertEquals(
            "ai-fitness-coach",
            decodedJwt.getClaimAsString("iss")
    );
}

    @Test
    void shouldRejectJwtWithTamperedSignature() {

        String validToken = generateValidToken();

        String[] parts = validToken.split("\\.");

        // Modifica il primo carattere della firma
        String signature = parts[2];

        char replacement = signature.charAt(0) == 'A'
                ? 'B'
                : 'A';

        String modifiedSignature =
                replacement + signature.substring(1);

        String tamperedToken =
                parts[0] + "." +
                parts[1] + "." +
                modifiedSignature;

        assertThrows(
                JwtException.class,
                () -> jwtDecoder.decode(tamperedToken)
        );
    }

    
@Test
void shouldRejectExpiredJwt() {

    Instant now = Instant.now();

    JwtClaimsSet claims = JwtClaimsSet.builder()
            .issuer("ai-fitness-coach")
            .subject(UUID.randomUUID().toString())
            .issuedAt(now.minusSeconds(7200))
            .expiresAt(now.minusSeconds(3600))
            .claim("email", "test@example.com")
            .build();

    JwsHeader header = JwsHeader
            .with(MacAlgorithm.HS256)
            .type("JWT")
            .build();

    String expiredToken = jwtEncoder.encode(
            JwtEncoderParameters.from(header, claims)
    ).getTokenValue();

    assertThrows(
            JwtException.class,
            () -> jwtDecoder.decode(expiredToken)
    );
}

@Test
void shouldRejectJwtWithInvalidIssuer() {

    Instant now = Instant.now();

    JwtClaimsSet claims = JwtClaimsSet.builder()
            .issuer("unauthorized-issuer")
            .subject(UUID.randomUUID().toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(3600))
            .claim("email", "test@example.com")
            .build();

    JwsHeader header = JwsHeader
            .with(MacAlgorithm.HS256)
            .type("JWT")
            .build();

    String tokenWithInvalidIssuer = jwtEncoder.encode(
            JwtEncoderParameters.from(header, claims)
    ).getTokenValue();

    assertThrows(
            JwtException.class,
            () -> jwtDecoder.decode(tokenWithInvalidIssuer)
    );
}

}
