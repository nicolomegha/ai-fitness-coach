package com.aifitness.coach;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * Consiglio del coach, nel formato che Claude deve restituire (output strutturato:
 * lo schema JSON è derivato da questa classe e la risposta è garantita conforme).
 */
public record CoachAdvice(

    @JsonPropertyDescription("Sintesi in 1-2 frasi di come sta andando il percorso, in italiano, tono incoraggiante ma onesto.")
    String summary,

    @JsonPropertyDescription("2-4 osservazioni concrete basate solo sui dati forniti (andamento del peso e delle misure, regolarità delle misurazioni).")
    List<String> observations,

    @JsonPropertyDescription("2-4 suggerimenti pratici per le prossime 1-2 settimane, coerenti con obiettivo, esperienza e giorni di allenamento.")
    List<Suggestion> suggestions,

    @JsonPropertyDescription("Avvertenza di sicurezza se i dati mostrano qualcosa da valutare con un medico (es. calo o aumento troppo rapido); stringa vuota se non serve.")
    String caution

) {

    public record Suggestion(
        @JsonPropertyDescription("Titolo breve, massimo 6 parole.")
        String title,

        @JsonPropertyDescription("Spiegazione in 1-2 frasi, concreta e realistica.")
        String detail
    ) {}
}
