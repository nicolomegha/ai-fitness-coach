package com.aifitness.chat;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Collegamento della chat al menu settimanale (implementato dal diario alimentare): il coach vede il menu
 * di oggi e può proporre sostituzioni, che l'utente conferma prima che vengano applicate.
 */
public interface MenuAssistant {

    /** Menu di oggi in forma compatta per il contesto della chat; vuoto se non c'è un menu. */
    Optional<String> todayMenu(UUID userId);

    /** L'utente ha un menu settimanale. */
    boolean hasMenu(UUID userId);

    /**
     * Se l'ultimo messaggio chiede di cambiare alimenti del menu, la proposta di modifica (validata:
     * alimenti presenti nel menu e sostituti ammessi da dieta ed esclusioni). Usa il modello AI.
     *
     * @return vuoto se il messaggio non chiede modifiche o non ne risultano di valide
     */
    Optional<Proposal> propose(UUID userId, List<ChatMessage> conversation);

    /**
     * Proposta mostrata in chat con "Applica al menu".
     *
     * @param reply risposta del coach che accompagna la proposta
     */
    record Proposal(String reply, UUID planId, List<Change> changes) {}

    /**
     * Una sostituzione.
     *
     * @param day       1-7, oppure 0 = tutta la settimana
     * @param meal      BREAKFAST, LUNCH, DINNER, SNACK, oppure {@code null} = tutti i pasti
     * @param where     descrizione leggibile ("Lunedì, pranzo", "tutta la settimana")
     * @param occurrences quante volte compare l'alimento nel perimetro indicato
     * @param grams     grammi del sostituto alla prima occorrenza (stesse calorie dell'originale)
     */
    record Change(int day, String meal, String where, String from, String to, int occurrences, double grams) {}

    MenuAssistant NONE = new MenuAssistant() {
        @Override public Optional<String> todayMenu(UUID userId) { return Optional.empty(); }
        @Override public boolean hasMenu(UUID userId) { return false; }
        @Override public Optional<Proposal> propose(UUID userId, List<ChatMessage> conversation) { return Optional.empty(); }
    };
}
