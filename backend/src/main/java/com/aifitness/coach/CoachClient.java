package com.aifitness.coach;

/**
 * Genera il consiglio della scheda "Il tuo coach" a partire dai dati dell'utente.
 * Oggi l'unica implementazione è {@link RuleBasedCoachClient} (gratuita, locale);
 * l'interfaccia permette di sostituirla senza toccare service e controller.
 */
public interface CoachClient {

    /**
     * @param model identificativo di chi ha risposto (es. "rules-v1")
     */
    record Result(CoachAdvice advice, String model) {}

    Result generate(CoachInput input);

    /** Se ogni generazione ha un costo: in quel caso si applica l'intervallo minimo tra due richieste. */
    default boolean hasCost() {
        return true;
    }

    /** Il servizio che genera i consigli non ha prodotto un risultato utilizzabile. */
    class UnavailableException extends RuntimeException {
        public UnavailableException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
