package com.aifitness.chat;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

/**
 * Conversazione inviata dal browser (il server non la salva). L'ultimo messaggio deve essere dell'utente.
 */
public record ChatRequest(
    @NotEmpty
    @Size(max = 40)
    List<@Valid ChatMessage> messages
) {}
