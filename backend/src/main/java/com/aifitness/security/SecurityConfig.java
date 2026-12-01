package com.aifitness.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecurityFilterChain security(
            HttpSecurity http,
            JwtDecoder jwtDecoder
    ) throws Exception {

        return http
                // API REST stateless con autenticazione Bearer
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session
                        -> session.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )
                // Regole di accesso agli endpoint
                .authorizeHttpRequests(auth -> auth
                        // Registrazione e login pubblici
                        .requestMatchers(
                                "/api/v1/auth/register",
                                "/api/v1/auth/login",
                                // Il cookie di rinnovo sostituisce il token: niente Bearer
                                "/api/v1/auth/refresh",
                                "/api/v1/auth/logout",
                                // Link ricevuti per email
                                "/api/v1/auth/verify-email",
                                "/api/v1/auth/password/forgot",
                                "/api/v1/auth/password/reset"
                        ).permitAll()
                        // Porta di gestione (8081, solo 127.0.0.1): salute e metriche senza dati personali
                        .requestMatchers(
                                "/actuator/health",
                                "/actuator/health/**",
                                "/actuator/info",
                                "/actuator/prometheus",
                                "/actuator/metrics",
                                "/actuator/metrics/**"
                        ).permitAll()
                        // Pagina d'errore interna di Spring: senza questa regola ogni errore
                        // (es. 400 di validazione) verrebbe trasformato in 403 da denyAll.
                        // Il dettaglio dell'errore non viene esposto (server.error.include-message=never).
                        .requestMatchers(
                                "/error"
                        ).permitAll()
                        // Accessibile soltanto con autenticazione valida
                        .requestMatchers(
                                "/api/v1/users/me",
                                "/api/v1/users/me/consents",
                                "/api/v1/users/me/export",
                                "/api/v1/users/me/password",
                                "/api/v1/users/me/verification",
                                "/api/v1/notifications",
                                "/api/v1/checkins",
                                "/api/v1/checkins/**",
                                "/api/v1/notifications/**",
                                "/api/v1/fitness/profile",
                                "/api/v1/fitness/targets",
                                "/api/v1/nutrition/**",
                                "/api/v1/training/**",
                                "/api/v1/overview",
                                "/api/v1/measurements",
                                "/api/v1/measurements/**",
                                "/api/v1/coach/**"
                        ).authenticated()
                        // Tutti gli altri endpoint rimangono bloccati
                        .anyRequest().denyAll()
                )
                // Disabilita autenticazione Basic e form login
                .httpBasic(basic -> basic.disable())
                .formLogin(form -> form.disable())
                // Abilita autenticazione JWT Bearer
                .oauth2ResourceServer(oauth2
                        -> oauth2.jwt(jwt
                                -> jwt
                                        .decoder(jwtDecoder)
                                        .jwtAuthenticationConverter(
                                                new JwtAuthenticationConverter()
                                        )
                        )
                )
                .build();
    }
}
