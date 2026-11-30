package com.aifitness.observability;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Dà a ogni richiesta un identificativo: lo riprende da {@code X-Request-Id} se valido (es. impostato da un proxy),
 * altrimenti lo genera. Compare in ogni riga di log della richiesta, nell'intestazione della risposta e nel corpo
 * degli errori 500, così un utente può comunicarlo e lo si ritrova nei log.
 *
 * <p>Registra anche gli errori non gestiti con il dettaglio tecnico (che non arriva mai al client).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";
    public static final String ATTRIBUTE = "requestId";
    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9-]{8,64}");
    private static final Logger log = LoggerFactory.getLogger(RequestIdFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String incoming = request.getHeader(HEADER);
        String id = incoming != null && VALID.matcher(incoming).matches() ? incoming : UUID.randomUUID().toString();
        request.setAttribute(ATTRIBUTE, id);
        response.setHeader(HEADER, id);
        MDC.put(ATTRIBUTE, id);
        try {
            chain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException e) {
            // Solo metodo e percorso: niente query string, che potrebbe contenere token dei link email.
            log.error("Errore non gestito su {} {}", request.getMethod(), request.getRequestURI(), e);
            throw e;
        } finally {
            MDC.remove(ATTRIBUTE);
        }
    }

    /** Anche la pagina d'errore interna (/error) mantiene lo stesso identificativo. */
    @Override
    protected boolean shouldNotFilterErrorDispatch() {
        return true;
    }
}
