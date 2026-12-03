package com.aifitness.chat;

import java.util.List;

/** Modello linguistico usato dalla chat. Separato da Groq, così service e test non fanno chiamate reali. */
public interface ChatModel {

    /**
     * @param system   istruzioni e dati dell'utente
     * @param messages conversazione, dalla più vecchia; l'ultimo messaggio è dell'utente
     * @return risposta del modello, testo semplice
     */
    String reply(String system, List<ChatMessage> messages);

    /**
     * Richiesta singola con risposta in formato JSON (modalità JSON del fornitore).
     *
     * @return il testo JSON restituito dal modello, da validare
     */
    String replyJson(String system, String user);

    /** Come {@link #replyJson(String, String)}, con un limite di token di risposta diverso dal predefinito. */
    default String replyJson(String system, String user, int maxCompletionTokens) {
        return replyJson(system, user);
    }

    /**
     * Richiesta con un'immagine JPEG (base64, senza prefisso) e risposta JSON, con il modello che legge le immagini.
     * Predefinito: non disponibile (es. nei test).
     */
    default String replyJsonWithImage(String system, String text, String jpegBase64) {
        throw new NotConfiguredException();
    }

    /** Come {@link #replyJsonWithImage(String, String, String)}, con un limite di token di risposta diverso. */
    default String replyJsonWithImage(String system, String text, String jpegBase64, int maxCompletionTokens) {
        return replyJsonWithImage(system, text, jpegBase64);
    }

    /** Manca la chiave API: la chat non è attiva su questo server. */
    class NotConfiguredException extends RuntimeException {
        public NotConfiguredException() {
            super("Chat not configured");
        }
    }

    /**
     * L'utente non ha dato il consenso alle funzioni AI: nessun dato va inviato al fornitore. Estende
     * {@link NotConfiguredException}, così chi ha già un piano di riserva a regole lo usa senza altro codice.
     */
    class ConsentRequiredException extends NotConfiguredException {
    }

    /** Il fornitore ha applicato un limite (richieste o token): riprovare dopo {@code retryAfterSeconds}. */
    class RateLimitedException extends RuntimeException {
        private final long retryAfterSeconds;

        public RateLimitedException(long retryAfterSeconds) {
            super("Chat provider rate limit");
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public long retryAfterSeconds() {
            return retryAfterSeconds;
        }
    }

    /** Errore del fornitore o risposta inutilizzabile. */
    class UnavailableException extends RuntimeException {
        public UnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
