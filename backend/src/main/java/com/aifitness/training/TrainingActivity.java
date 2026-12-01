package com.aifitness.training;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;

/** Tipi di allenamento tra cui l'utente sceglie (anche più di uno nella stessa settimana). */
public enum TrainingActivity {

    GYM("Palestra con pesi", Set.of("GYM")),
    BODYWEIGHT("Corpo libero", Set.of()),
    HIIT("Circuiti e HIIT", Set.of()),
    RUNNING("Corsa", Set.of()),
    CYCLING("Ciclismo", Set.of("BIKE", "GYM")),
    SWIMMING("Nuoto", Set.of("POOL")),
    WALKING("Camminata e trekking", Set.of()),
    YOGA("Yoga", Set.of()),
    PILATES("Pilates", Set.of()),
    MOBILITY("Mobilità e stretching", Set.of()),
    /** Attività descritta dall'utente (es. boxe, tennis, arrampicata). */
    OTHER("Altro", Set.of());

    /** Attrezzatura disponibile tra cui scegliere. */
    public static final Set<String> EQUIPMENT = Set.of("GYM", "DUMBBELLS", "KETTLEBELL", "BANDS", "BAR", "BIKE", "POOL");
    public static final Set<Integer> SESSION_MINUTES = Set.of(20, 30, 45, 60, 90);

    private final String label;
    /** Serve almeno una di queste attrezzature (vuoto: nessuna). */
    private final Set<String> requiresAnyOf;

    TrainingActivity(String label, Set<String> requiresAnyOf) {
        this.label = label;
        this.requiresAnyOf = requiresAnyOf;
    }

    public String label() {
        return label;
    }

    public boolean possibleWith(Set<String> equipment) {
        return requiresAnyOf.isEmpty() || requiresAnyOf.stream().anyMatch(equipment::contains);
    }

    public static Optional<TrainingActivity> of(String code) {
        return Arrays.stream(values()).filter(a -> a.name().equals(code)).findFirst();
    }
}
