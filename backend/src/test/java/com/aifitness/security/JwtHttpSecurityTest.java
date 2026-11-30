package com.aifitness.security;

import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.aifitness.users.UserController;

@WebMvcTest(UserController.class)
@Import({
    SecurityConfig.class,
    JwtHttpSecurityTest.TestJwtConfig.class
})
class JwtHttpSecurityTest {

    @org.springframework.test.context.bean.override.mockito.MockitoBean
    private com.aifitness.auth.UserRepository users;


    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtEncoder jwtEncoder;

    @TestConfiguration(proxyBeanMethods = false)
    static class TestJwtConfig {

        private static final String ISSUER = "ai-fitness-coach";

        @Bean
        SecretKey testJwtSecretKey() {

            byte[] keyBytes = new byte[32];

            for (int i = 0; i < keyBytes.length; i++) {
                keyBytes[i] = (byte) (i + 1);
            }

            String secret = Base64.getEncoder()
                    .encodeToString(keyBytes);

            return new JwtConfig().jwtSecretKey(secret);
        }

        @Bean
        JwtEncoder jwtEncoder(SecretKey testJwtSecretKey) {
            return new JwtConfig().jwtEncoder(testJwtSecretKey);
        }

        @Bean
        JwtDecoder jwtDecoder(SecretKey testJwtSecretKey) {
            return new JwtConfig().jwtDecoder(
                    testJwtSecretKey,
                    ISSUER
            );
        }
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
    void shouldRejectTamperedJwtOverHttp() throws Exception {

        String validToken = generateValidToken();

        String[] parts = validToken.split("\\.");

        String signature = parts[2];

        char replacement = signature.charAt(0) == 'A'
                ? 'B'
                : 'A';

        String tamperedSignature
                = replacement + signature.substring(1);

        String tamperedToken
                = parts[0] + "."
                + parts[1] + "."
                + tamperedSignature;

        mockMvc.perform(
                get("/api/v1/users/me")
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer " + tamperedToken
                        )
        )
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldAcceptValidJwtOverHttp() throws Exception {

        String validToken = generateValidToken();

        mockMvc.perform(
                get("/api/v1/users/me")
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer " + validToken
                        )
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.email").value("test@example.com"));
    }

    @Test
    void shouldRejectExpiredJwtOverHttp() throws Exception {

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

        mockMvc.perform(
                get("/api/v1/users/me")
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer " + expiredToken
                        )
        )
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldRejectJwtWithInvalidIssuerOverHttp() throws Exception {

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

        String invalidIssuerToken = jwtEncoder.encode(
                JwtEncoderParameters.from(header, claims)
        ).getTokenValue();

        mockMvc.perform(
                get("/api/v1/users/me")
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer " + invalidIssuerToken
                        )
        )
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldRejectAccessToUnauthorizedEndpoint() throws Exception {

        String validToken = generateValidToken();

        mockMvc.perform(
                get("/api/v1/admin")
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer " + validToken
                        )
        )
                .andExpect(status().isForbidden());
    }

}
