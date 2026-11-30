package com.aifitness.chat;

/**
 * @param reply           risposta del coach, testo semplice
 * @param remainingToday  messaggi ancora disponibili oggi per questo utente
 * @param proposal        modifica del menu proposta, da confermare; {@code null} se il messaggio non la chiedeva
 */
public record ChatResponse(String reply, int remainingToday, MenuAssistant.Proposal proposal) {

    public ChatResponse(String reply, int remainingToday) {
        this(reply, remainingToday, null);
    }
}
