package com.aifitness.privacy;

import java.util.UUID;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * I dati personali si trattano solo con il consenso esplicito ai dati relativi alla salute, per la versione
 * in vigore dell'informativa. Senza, le API dei dati rispondono {@code 403 CONSENT_REQUIRED}; restano
 * disponibili autenticazione e le API dell'account ({@code /users/me/**}: consensi, esportazione, cancellazione).
 *
 * <p>Il controllo è registrato da questa configurazione (non da un {@code WebMvcConfigurer} annotato), così i
 * test dei singoli controller non lo caricano.
 */
@Configuration
public class ConsentConfig {

    @Bean
    WebMvcConfigurer consentInterceptor(ConsentService consents) {
        HandlerInterceptor interceptor = new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
                Authentication auth = SecurityContextHolder.getContext().getAuthentication();
                if (!(auth instanceof JwtAuthenticationToken jwt)) return true; // le regole di accesso le applica la sicurezza
                if (consents.hasHealthDataConsent(UUID.fromString(jwt.getToken().getSubject()))) return true;
                response.setStatus(HttpStatus.FORBIDDEN.value());
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.getWriter().write("{\"error\":\"CONSENT_REQUIRED\"}");
                return false;
            }
        };
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(interceptor)
                    .addPathPatterns("/api/v1/**")
                    .excludePathPatterns("/api/v1/auth/**", "/api/v1/users/me", "/api/v1/users/me/**");
            }
        };
    }
}
