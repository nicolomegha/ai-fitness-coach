package com.aifitness.privacy;

import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Primary;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import com.aifitness.chat.ChatMessage;
import com.aifitness.chat.ChatModel;
import com.aifitness.chat.GroqChatModel;
import com.aifitness.observability.AppMetrics;

/**
 * Il {@link ChatModel} usato da tutta l'app: inoltra a Groq solo se l'utente della richiesta ha dato il consenso
 * alle funzioni AI per l'informativa in vigore. Un unico punto di controllo, così nessuna funzione (presente o
 * futura) può inviare dati al fornitore senza consenso. Senza consenso lancia
 * {@link ChatModel.ConsentRequiredException}: chat e stima dei pasti rispondono {@code 403 AI_CONSENT_REQUIRED},
 * piani e menu passano alla versione a regole. Senza un utente autenticato non inoltra nulla.
 */
@Primary
@Component
public class ConsentGuardedChatModel implements ChatModel {

    private final GroqChatModel delegate;
    private final ConsentService consents;

    public ConsentGuardedChatModel(GroqChatModel delegate, ConsentService consents) {
        this.delegate = delegate;
        this.consents = consents;
    }

    @Override
    public String reply(String system, List<ChatMessage> messages) {
        return call("chat", () -> delegate.reply(system, messages));
    }

    @Override
    public String replyJson(String system, String user) {
        return call("json", () -> delegate.replyJson(system, user));
    }

    @Override
    public String replyJson(String system, String user, int maxCompletionTokens) {
        return call("json", () -> delegate.replyJson(system, user, maxCompletionTokens));
    }

    @Override
    public String replyJsonWithImage(String system, String text, String jpegBase64) {
        return call("vision", () -> delegate.replyJsonWithImage(system, text, jpegBase64));
    }

    @Override
    public String replyJsonWithImage(String system, String text, String jpegBase64, int maxCompletionTokens) {
        return call("vision", () -> delegate.replyJsonWithImage(system, text, jpegBase64, maxCompletionTokens));
    }

    /** Controlla il consenso, poi chiama il modello registrando esito e durata (metrica formaai.ai.requests). */
    private String call(String kind, java.util.function.Supplier<String> request) {
        long start = System.nanoTime();
        String outcome = "error";
        try {
            check();
            String result = request.get();
            outcome = "ok";
            return result;
        } catch (ChatModel.ConsentRequiredException e) {
            outcome = "consent_required";
            throw e;
        } catch (ChatModel.NotConfiguredException e) {
            outcome = "not_configured";
            throw e;
        } catch (ChatModel.RateLimitedException e) {
            outcome = "rate_limited";
            throw e;
        } catch (ChatModel.UnavailableException e) {
            outcome = "unavailable";
            throw e;
        } finally {
            AppMetrics.ai(kind, outcome, java.time.Duration.ofNanos(System.nanoTime() - start));
        }
    }

    private void check() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!(auth instanceof JwtAuthenticationToken jwt)) throw new ChatModel.ConsentRequiredException();
        consents.requireAiConsent(UUID.fromString(jwt.getToken().getSubject()));
    }
}
