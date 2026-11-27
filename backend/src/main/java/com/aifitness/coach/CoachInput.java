package com.aifitness.coach;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Dati dell'utente passati al coach (a regole o AI): solo numeri, date e valori ammessi,
 * nessun dato identificativo e nessun testo libero.
 *
 * @param measurements misurazioni recenti in ordine cronologico (dalla più vecchia)
 */
public record CoachInput(
    LocalDate today,
    int age,
    int heightCm,
    BigDecimal weightKg,
    String goal,
    String experienceLevel,
    int trainingDaysPerWeek,
    List<Point> measurements
) {

    /** Una misurazione; i valori non misurati sono {@code null}. */
    public record Point(LocalDate date, BigDecimal weightKg, BigDecimal waistCm, BigDecimal hipCm, BigDecimal chestCm) {}
}
