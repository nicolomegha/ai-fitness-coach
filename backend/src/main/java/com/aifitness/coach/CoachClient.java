package com.aifitness.coach;

/**
 * Genera un consiglio a partire dai dati dell'utente. Due implementazioni:
 * {@link RuleBasedCoachClient} (gratuita, predefinita) e {@link AnthropicCoachClient} (Claude, a pagamento).
 * La scelta avviene in {@link CoachConfig} solo tramite variabili d'ambiente.
 */
public interface CoachClient {

    /**
     * @param model identificativo di chi ha risposto: un modello Claude, oppure "rules-…" per il coach a regole
     */
    record Result(CoachAdvice advice, String model) {}

    Result generate(CoachInput input);

    /** Se ogni generazione ha un costo: in quel caso si applica l'intervallo minimo tra due richieste. */
    default boolean hasCost() {
        return true;
    }

    /** Il servizio AI non ha prodotto un consiglio utilizzabile (errore, rifiuto, risposta troncata). */
    class UnavailableException extends RuntimeException {
        public UnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
