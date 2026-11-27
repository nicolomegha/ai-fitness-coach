package com.aifitness.coach;

/**
 * Genera un consiglio a partire dal riepilogo dei dati dell'utente.
 * Interfaccia separata dall'SDK, così service e test non dipendono da chiamate reali (a pagamento).
 */
public interface CoachClient {

    /** Risultato con il modello che ha effettivamente risposto (può cambiare in caso di fallback). */
    record Result(CoachAdvice advice, String model) {}

    Result generate(String userData);

    /** Il coach non è configurato (manca ANTHROPIC_API_KEY). */
    class NotConfiguredException extends RuntimeException {
        public NotConfiguredException() {
            super("Coach AI not configured");
        }
    }

    /** Il servizio AI non ha prodotto un consiglio utilizzabile (errore, rifiuto, risposta troncata). */
    class UnavailableException extends RuntimeException {
        public UnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
