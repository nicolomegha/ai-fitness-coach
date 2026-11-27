package com.aifitness.coach;

import java.util.UUID;

/** Aggiunge ai dati del coach diario alimentare e allenamenti (vedi {@link CoachContext}). */
@FunctionalInterface
public interface CoachEnricher {

    CoachInput enrich(CoachInput base, UUID userId);

    /** Nessun arricchimento: solo profilo e misure. */
    CoachEnricher NONE = (base, userId) -> base;
}
