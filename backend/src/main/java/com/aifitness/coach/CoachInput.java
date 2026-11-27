package com.aifitness.coach;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Dati dell'utente passati al coach (a regole o AI): solo numeri, date e valori ammessi,
 * nessun dato identificativo e nessun testo libero scritto dall'utente.
 *
 * @param measurements misurazioni recenti in ordine cronologico (dalla più vecchia)
 * @param nutrition    riassunto del diario alimentare; {@code null} se non disponibile
 * @param training     riassunto degli allenamenti; {@code null} se non disponibile
 */
public record CoachInput(
    LocalDate today,
    int age,
    int heightCm,
    BigDecimal weightKg,
    String goal,
    String experienceLevel,
    int trainingDaysPerWeek,
    List<Point> measurements,
    Nutrition nutrition,
    Training training
) {

    /** Solo profilo e misure (senza diario alimentare e allenamenti). */
    public CoachInput(LocalDate today, int age, int heightCm, BigDecimal weightKg, String goal, String experienceLevel,
                      int trainingDaysPerWeek, List<Point> measurements) {
        this(today, age, heightCm, weightKg, goal, experienceLevel, trainingDaysPerWeek, measurements, null, null);
    }

    public CoachInput with(Nutrition nutrition, Training training) {
        return new CoachInput(today, age, heightCm, weightKg, goal, experienceLevel, trainingDaysPerWeek, measurements,
            nutrition, training);
    }

    /** Una misurazione; i valori non misurati sono {@code null}. */
    public record Point(LocalDate date, BigDecimal weightKg, BigDecimal waistCm, BigDecimal hipCm, BigDecimal chestCm) {}

    /**
     * Diario alimentare degli ultimi {@code windowDays} giorni: medie sui soli giorni registrati.
     *
     * @param targetKcal calorie obiettivo; {@code null} se il profilo è incompleto
     * @param tdeeSource OBSERVED (dal diario e dal peso) o FORMULA; {@code null} senza obiettivi
     */
    public record Nutrition(int windowDays, int loggedDays, double avgKcal, double avgProteinG, double avgCarbsG,
                            double avgFatG, Integer targetKcal, Integer targetProteinG, Integer tdeeKcal, String tdeeSource) {}

    /**
     * Allenamenti delle ultime {@code weeks} settimane complete (esclusa quella in corso).
     *
     * @param planSessions sessioni del piano attivo (0 se non c'è un piano)
     * @param lifts        esercizi con carico il cui massimale stimato è cambiato nel periodo
     * @param lastWorkout  data dell'ultimo allenamento; {@code null} se non ce ne sono
     */
    public record Training(int weeks, double avgSessionsPerWeek, int sessionsThisWeek, Integer targetPerWeek,
                           int planSessions, int planDoneThisWeek, List<Lift> lifts, LocalDate lastWorkout) {}

    /** Massimale stimato (Epley) a inizio e fine periodo. */
    public record Lift(String name, double fromKg, double toKg) {}
}
