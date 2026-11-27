package com.aifitness.targets;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Obiettivi giornalieri stimati dai dati del profilo. Funzione pura: stessi dati, stesso risultato.
 *
 * <ol>
 *   <li>Metabolismo basale (BMR) con la formula Mifflin-St Jeor.</li>
 *   <li>Fattore di attività = attività quotidiana (esclusi gli allenamenti) + 0,05 per ogni
 *       allenamento settimanale. Stima prudente: le tabelle classiche tendono a sovrastimare.</li>
 *   <li>Calorie = fabbisogno (TDEE) corretto per l'obiettivo, con deficit e surplus limitati
 *       e una soglia minima di sicurezza.</li>
 *   <li>Macronutrienti: proteine in g/kg (peso di riferimento limitato a BMI 27 per non
 *       gonfiarle con pesi elevati), grassi al 25% delle calorie, carboidrati il resto.</li>
 * </ol>
 *
 * È una stima di partenza: quando ci saranno abbastanza dati su pasti e peso potrà essere
 * corretta sul fabbisogno reale osservato.
 */
public final class TargetCalculator {

    public record Input(
        String sex,
        LocalDate birthDate,
        int heightCm,
        BigDecimal weightKg,
        String activityLevel,
        int trainingDaysPerWeek,
        String fitnessGoal
    ) {}

    /** Attività quotidiana senza allenamenti. */
    static final Map<String, Double> LIFESTYLE_FACTOR = Map.of(
        "SEDENTARY", 1.20,
        "LIGHT", 1.30,
        "ACTIVE", 1.45,
        "VERY_ACTIVE", 1.60
    );

    static final double PER_TRAINING_DAY = 0.05;
    static final double MAX_ACTIVITY_FACTOR = 2.2;

    static final double WEIGHT_LOSS_SHARE = 0.20;
    static final int MAX_DEFICIT_KCAL = 750;
    static final double MUSCLE_GAIN_SHARE = 0.10;
    static final int MAX_SURPLUS_KCAL = 300;

    static final int MIN_KCAL_FEMALE = 1200;
    static final int MIN_KCAL_MALE = 1500;

    static final Map<String, Double> PROTEIN_G_PER_KG = Map.of(
        "WEIGHT_LOSS", 2.0,
        "MAINTENANCE", 1.6,
        "MUSCLE_GAIN", 1.8
    );
    static final double PROTEIN_REFERENCE_BMI = 27.0;
    static final double FAT_SHARE = 0.25;
    static final double MIN_FAT_G_PER_KG = 0.6;

    /** Energia di 1 kg di peso corporeo, per stimare la variazione settimanale attesa. */
    static final double KCAL_PER_KG = 7700.0;

    /** Massimo scostamento del fabbisogno osservato dalla formula: protegge da diari incompleti. */
    static final double MAX_OBSERVED_DEVIATION = 0.20;

    private TargetCalculator() {
    }

    public static Targets calculate(Input in, LocalDate today) {
        return calculate(in, today, null);
    }

    /**
     * @param observed fabbisogno osservato da diario e peso ({@link EnergyBalance}); {@code null} se non ci
     *                 sono abbastanza dati. Se presente sostituisce la stima della formula, entro ±20%.
     */
    public static Targets calculate(Input in, LocalDate today, EnergyBalance.Observed observed) {
        double weight = in.weightKg().doubleValue();
        double heightM = in.heightCm() / 100.0;
        int age = Period.between(in.birthDate(), today).getYears();
        boolean male = "MALE".equals(in.sex());
        List<String> notes = new ArrayList<>();

        double bmi = weight / (heightM * heightM);
        double bmr = 10 * weight + 6.25 * in.heightCm() - 5 * age + (male ? 5 : -161);

        double factor = Math.min(MAX_ACTIVITY_FACTOR,
            LIFESTYLE_FACTOR.get(in.activityLevel()) + PER_TRAINING_DAY * in.trainingDaysPerWeek());
        double formulaTdee = bmr * factor;
        double tdee = formulaTdee;
        String tdeeSource = "FORMULA";
        Integer observedTdee = null;
        Integer observedDays = null;
        // Un valore fuori da ogni plausibilità indica dati incompleti (pasti non segnati): si ignora.
        if (observed != null && observed.tdeeKcal() >= bmr && observed.tdeeKcal() <= bmr * MAX_ACTIVITY_FACTOR * 1.2) {
            observedTdee = roundTo(observed.tdeeKcal(), 10);
            observedDays = observed.loggedDays();
            tdee = Math.max(formulaTdee * (1 - MAX_OBSERVED_DEVIATION),
                Math.min(formulaTdee * (1 + MAX_OBSERVED_DEVIATION), observed.tdeeKcal()));
            tdeeSource = "OBSERVED";
            if (tdee != observed.tdeeKcal()) {
                notes.add("Dai tuoi dati risulta un fabbisogno di circa " + observedTdee + " kcal, molto diverso dalla "
                    + "stima: lo usiamo fino a un massimo del 20% di differenza. Controlla di registrare tutti i pasti.");
            }
        }

        double adjustment = switch (in.fitnessGoal()) {
            case "WEIGHT_LOSS" -> {
                if (bmi < 18.5) {
                    notes.add("Il tuo BMI è sotto 18,5: invece del deficit calorico ti proponiamo il mantenimento. "
                        + "Prima di cercare di dimagrire parlane con un medico.");
                    yield 0;
                }
                yield -Math.min(WEIGHT_LOSS_SHARE * tdee, MAX_DEFICIT_KCAL);
            }
            case "MUSCLE_GAIN" -> Math.min(MUSCLE_GAIN_SHARE * tdee, MAX_SURPLUS_KCAL);
            default -> 0;
        };

        int floor = male ? MIN_KCAL_MALE : MIN_KCAL_FEMALE;
        double calories = tdee + adjustment;
        if (calories < floor) {
            calories = floor;
            notes.add("Le calorie sono alzate alla soglia minima di " + floor
                + " kcal: scendere sotto non è consigliato senza un professionista.");
        }
        int kcal = roundTo(calories, 10);
        int tdeeRounded = roundTo(tdee, 10);

        double referenceWeight = Math.min(weight, PROTEIN_REFERENCE_BMI * heightM * heightM);
        int protein = (int) Math.round(referenceWeight * PROTEIN_G_PER_KG.get(in.fitnessGoal()));
        int fat = (int) Math.round(Math.max(FAT_SHARE * kcal / 9.0, MIN_FAT_G_PER_KG * referenceWeight));
        int carbs = (int) Math.max(0, Math.round((kcal - protein * 4 - fat * 9) / 4.0));

        int fiber = (int) Math.round(14.0 * kcal / 1000.0);
        int water = roundTo(35 * weight, 100);

        BigDecimal weeklyChange = BigDecimal.valueOf((kcal - tdee) * 7 / KCAL_PER_KG)
            .setScale(2, RoundingMode.HALF_UP);

        if (weight > referenceWeight) {
            notes.add("Le proteine sono calcolate su un peso di riferimento di "
                + Math.round(referenceWeight) + " kg, più adatto del peso attuale per questo calcolo.");
        }

        return new Targets(
            age,
            BigDecimal.valueOf(bmi).setScale(1, RoundingMode.HALF_UP),
            (int) Math.round(bmr),
            BigDecimal.valueOf(factor).setScale(2, RoundingMode.HALF_UP),
            tdeeRounded,
            kcal - tdeeRounded,
            kcal,
            protein,
            carbs,
            fat,
            fiber,
            water,
            in.trainingDaysPerWeek(),
            weeklyChange,
            List.copyOf(notes),
            tdeeSource,
            roundTo(formulaTdee, 10),
            observedTdee,
            observedDays
        );
    }

    private static int roundTo(double value, int step) {
        return (int) (Math.round(value / step) * step);
    }

    /** Valori calcolati; le calorie dei macro sono 4/4/9 kcal per grammo. */
    public record Targets(
        int age,
        BigDecimal bmi,
        int bmrKcal,
        BigDecimal activityFactor,
        int tdeeKcal,
        int adjustmentKcal,
        int calories,
        int proteinG,
        int carbsG,
        int fatG,
        int fiberG,
        int waterMl,
        int trainingSessionsPerWeek,
        BigDecimal expectedWeeklyChangeKg,
        List<String> notes,
        /** FORMULA oppure OBSERVED (fabbisogno ricavato da diario alimentare e peso). */
        String tdeeSource,
        int formulaTdeeKcal,
        /** Fabbisogno osservato prima del limite del ±20%; {@code null} senza dati sufficienti. */
        Integer observedTdeeKcal,
        Integer observedDays
    ) {}
}
