package com.aifitness.training;

import java.util.List;

/**
 * Contenuto di un piano settimanale. Le sessioni sono numerate 1..N nell'ordine in cui farle,
 * non legate a un giorno della settimana: l'utente sceglie quando.
 */
public record PlanContent(String title, String summary, List<Session> sessions, List<String> tips) {

    /**
     * @param day     numero della sessione (1..7)
     * @param type    tipo di allenamento ({@link TrainingActivity}); {@code null} nei piani creati prima delle preferenze
     * @param minutes durata indicativa; {@code null} nei piani precedenti
     */
    public record Session(int day, String name, String focus, List<PlanExercise> exercises, String type, Integer minutes) {

        /** Sessione dei piani precedenti alle preferenze (solo palestra). */
        public Session(int day, String name, String focus, List<PlanExercise> exercises) {
            this(day, name, focus, exercises, null, null);
        }
    }

    /**
     * @param exerciseKey chiave del catalogo, {@code null} se l'esercizio non è nel catalogo
     * @param reps        ripetizioni o durata come testo ("8-10", "30 s", "20 min")
     */
    public record PlanExercise(String exerciseKey, String name, int sets, String reps, int restSec, String notes) {}
}
