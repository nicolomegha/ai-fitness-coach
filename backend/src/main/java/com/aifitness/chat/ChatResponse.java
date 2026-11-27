package com.aifitness.chat;

/**
 * @param reply           risposta del coach, testo semplice
 * @param remainingToday  messaggi ancora disponibili oggi per questo utente
 */
public record ChatResponse(String reply, int remainingToday) {}
