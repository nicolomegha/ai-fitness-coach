package com.aifitness.auth;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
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
 * Un token di accesso non vale più se l'account è stato eliminato o se la password è cambiata dopo la sua emissione
 * (es. recupero dopo un furto): la richiesta riceve {@code 401 SESSION_REVOKED}. Senza questo controllo resterebbe
 * valido fino alla scadenza naturale (15 minuti).
 *
 * <p>Registrato da questa configurazione, così i test dei singoli controller non lo caricano.
 */
@Configuration
public class SessionValidityConfig {

    @Bean
    WebMvcConfigurer sessionValidityInterceptor(UserRepository users) {
        HandlerInterceptor interceptor = new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
                Authentication auth = SecurityContextHolder.getContext().getAuthentication();
                if (!(auth instanceof JwtAuthenticationToken jwt)) return true;
                Optional<User> user = users.findById(UUID.fromString(jwt.getToken().getSubject()));
                Instant issued = jwt.getToken().getIssuedAt();
                if (user.isPresent() && !revoked(user.get().passwordChangedAt, issued)) return true;
                response.setStatus(HttpStatus.UNAUTHORIZED.value());
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.getWriter().write("{\"error\":\"SESSION_REVOKED\"}");
                return false;
            }
        };
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(interceptor)
                    .addPathPatterns("/api/v1/**")
                    .excludePathPatterns("/api/v1/auth/**")
                    .order(Ordered.HIGHEST_PRECEDENCE);
            }
        };
    }

    /** I JWT hanno l'istante di emissione al secondo: il confronto si fa al secondo. */
    static boolean revoked(Instant passwordChangedAt, Instant issuedAt) {
        if (passwordChangedAt == null) return false;
        if (issuedAt == null) return true;
        return issuedAt.isBefore(passwordChangedAt.truncatedTo(ChronoUnit.SECONDS));
    }
}
