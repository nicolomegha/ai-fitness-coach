package com.aifitness.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Un messaggio della conversazione: "user" (l'utente) o "assistant" (il coach). */
public record ChatMessage(

    @NotBlank
    @Pattern(regexp = "user|assistant")
    String role,

    @NotBlank
    @Size(max = ChatMessage.MAX_LENGTH)
    String content

) {
    public static final int MAX_LENGTH = 2000;
}
