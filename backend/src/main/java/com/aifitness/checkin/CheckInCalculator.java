package com.aifitness.checkin;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Riepilogo di una settimana e consigli, da dati già aggregati: nessun accesso al database (testabile da solo).
 */
public final class CheckInCalculator {

    /** Un giorno di diario vale per le medie solo se "completo" (almeno questa energia registrata). */
    static final int COMPLETE_DAY_KCAL = 800;
    static final int MAX_SUGGESTIONS = 4;

    private CheckInCalculator() {
    }

    /**
     * @param dayKcal        calorie registrate per ciascuno dei 7 giorni (0 se nessuna voce)
     * @param dayProtein     proteine per giorno
     * @param weekWeights    pesate della settimana
     * @param previousWeights pesate della settimana precedente
     * @param previousCalories obiettivo calorico dell'ultimo check-in (null se è il primo)
     * @param menuTargetKcal media degli obiettivi del menu attivo (null senza menu)
     */
    public record Input(LocalDate weekStart, String goal, double[] dayKcal, double[] dayProtein, List<Double> weekWeights,
                        List<Double> previousWeights, int sessions, Integer targetSessions, int minutes, int targetKcal,
                        int targetProteinG, String tdeeSource, Integer observedTdeeKcal, BigDecimal expectedChangeKg,
                        Integer previousCalories, Integer menuTargetKcal) {}

    public record WeightPart(BigDecimal avgKg, BigDecimal previousAvgKg, BigDecimal changeKg, int weighIns, BigDecimal expectedChangeKg) {}

    public record NutritionPart(int daysLogged, int completeDays, Integer avgKcal, Integer avgProteinG, int targetKcal,
                                int targetProteinG, int daysOnTarget) {}

    public record TrainingPart(int sessions, Integer target, int minutes) {}

    public record TargetsPart(int calories, int proteinG, String tdeeSource, Integer observedTdeeKcal, Integer previousCalories) {}

    public record CheckIn(LocalDate weekStart, LocalDate weekEnd, WeightPart weight, NutritionPart nutrition,
                          TrainingPart training, TargetsPart targets, boolean menuOutdated, List<String> highlights,
                          List<String> suggestions) {}

    public static CheckIn calculate(Input in) {
        int logged = 0;
        int complete = 0;
        int onTarget = 0;
        double kcalSum = 0;
        double proteinSum = 0;
        for (int i = 0; i < 7; i++) {
            if (in.dayKcal()[i] > 0) logged++;
            if (in.dayKcal()[i] >= COMPLETE_DAY_KCAL) {
                complete++;
                kcalSum += in.dayKcal()[i];
                proteinSum += in.dayProtein()[i];
                if (Math.abs(in.dayKcal()[i] - in.targetKcal()) <= in.targetKcal() * 0.10) onTarget++;
            }
        }
        Integer avgKcal = complete == 0 ? null : (int) Math.round(kcalSum / complete);
        Integer avgProtein = complete == 0 ? null : (int) Math.round(proteinSum / complete);
        NutritionPart nutrition = new NutritionPart(logged, complete, avgKcal, avgProtein, in.targetKcal(), in.targetProteinG(), onTarget);

        BigDecimal avg = mean(in.weekWeights());
        BigDecimal prev = mean(in.previousWeights());
        BigDecimal change = avg != null && prev != null ? avg.subtract(prev) : null;
        WeightPart weight = new WeightPart(avg, prev, change, in.weekWeights().size(), in.expectedChangeKg());
        TrainingPart training = new TrainingPart(in.sessions(), in.targetSessions(), in.minutes());
        TargetsPart targets = new TargetsPart(in.targetKcal(), in.targetProteinG(), in.tdeeSource(), in.observedTdeeKcal(),
            in.previousCalories());
        boolean menuOutdated = in.menuTargetKcal() != null
            && Math.abs(in.menuTargetKcal() - in.targetKcal()) > in.targetKcal() * 0.05;

        List<String> highlights = new ArrayList<>();
        List<String> suggestions = new ArrayList<>();

        // Obiettivi cambiati dall'ultimo check-in.
        if (in.previousCalories() != null && Math.abs(in.previousCalories() - in.targetKcal()) >= 50) {
            highlights.add("Obiettivo calorico aggiornato da " + kcal(in.previousCalories()) + " a " + kcal(in.targetKcal()) + " kcal: "
                + ("OBSERVED".equals(in.tdeeSource())
                    ? "calcolato sul tuo fabbisogno reale (diario e andamento del peso)."
                    : "segue il tuo peso attuale."));
        }

        // Diario.
        if (logged == 7) highlights.add("Diario compilato tutti i 7 giorni: ottima costanza.");
        else if (logged < 5) {
            suggestions.add("Hai registrato i pasti in " + logged + (logged == 1 ? " giorno" : " giorni") + " su 7: con almeno 5 giorni "
                + "medie e fabbisogno osservato diventano affidabili. Il promemoria del diario può aiutare.");
        }
        if (avgProtein != null) {
            if (avgProtein >= in.targetProteinG() * 0.95) highlights.add("Proteine centrate: in media " + avgProtein + " g su " + in.targetProteinG() + " g.");
            else if (avgProtein < in.targetProteinG() * 0.85) {
                suggestions.add("Proteine in media " + avgProtein + " g su " + in.targetProteinG() + " g: aggiungi una fonte proteica "
                    + "a colazione o negli spuntini (yogurt greco, uova, legumi, tonno).");
            }
        }
        if (avgKcal != null) {
            if ("WEIGHT_LOSS".equals(in.goal()) && avgKcal > in.targetKcal() * 1.10) {
                suggestions.add("Calorie in media " + kcal(avgKcal) + " su " + kcal(in.targetKcal()) + " kcal: per dimagrire riduci "
                    + "condimenti, snack e bevande zuccherate, i modi più semplici per togliere 200-300 kcal.");
            } else if ("MUSCLE_GAIN".equals(in.goal()) && avgKcal < in.targetKcal() * 0.90) {
                suggestions.add("Calorie in media " + kcal(avgKcal) + " su " + kcal(in.targetKcal()) + " kcal: per aumentare la massa "
                    + "ne servono di più. Aggiungi uno spuntino (frutta secca, yogurt, pane) o porzioni un po' più grandi.");
            }
        }

        // Peso.
        if (in.weekWeights().size() < 2) {
            suggestions.add("Pesati 2-3 volte a settimana, al mattino a digiuno: la media è molto più affidabile del singolo dato.");
        } else if (change != null) {
            double c = change.doubleValue();
            double expected = in.expectedChangeKg() == null ? 0 : in.expectedChangeKg().doubleValue();
            if ("WEIGHT_LOSS".equals(in.goal())) {
                if (c < -1.0) suggestions.add("Stai scendendo di " + kg(-c) + " kg a settimana: più di 1 kg rischia di farti perdere muscolo. "
                    + "Aumenta un po' le calorie, soprattutto dalle proteine.");
                else if (c > 0.2) suggestions.add("Il peso medio è salito di " + kg(c) + " kg. Se è un episodio è normale (acqua, sale, ciclo); "
                    + "se si ripete la prossima settimana, togli 100-150 kcal al giorno.");
                else if (c <= -0.1) highlights.add("Peso medio in calo di " + kg(-c) + " kg: in linea con l'obiettivo.");
            } else if ("MUSCLE_GAIN".equals(in.goal())) {
                if (c < -0.1) suggestions.add("Il peso medio è sceso di " + kg(-c) + " kg: per aumentare la massa serve un leggero surplus. "
                    + "Aggiungi circa 150-200 kcal al giorno.");
                else if (c > 0.6) suggestions.add("Il peso sale di " + kg(c) + " kg a settimana: un po' veloce, rischi di accumulare grasso. "
                    + "Togli 100-150 kcal al giorno.");
                else if (c >= 0.05) highlights.add("Peso medio in aumento di " + kg(c) + " kg: in linea con l'obiettivo.");
            } else if (Math.abs(c - expected) <= 0.3) {
                highlights.add("Peso stabile (" + (c >= 0 ? "+" : "−") + kg(Math.abs(c)) + " kg): in linea con il mantenimento.");
            }
        }

        // Allenamento.
        if (in.targetSessions() != null && in.targetSessions() > 0) {
            if (in.sessions() >= in.targetSessions()) {
                highlights.add("Tutti gli allenamenti previsti fatti (" + in.sessions() + "/" + in.targetSessions() + ").");
            } else {
                suggestions.add("Allenamenti: " + in.sessions() + " su " + in.targetSessions() + " previsti. Fissa i giorni in calendario "
                    + "come un appuntamento, o attiva il promemoria dell'allenamento.");
            }
        }

        if (menuOutdated) {
            suggestions.add("Il menu settimanale era calcolato su circa " + kcal(in.menuTargetKcal()) + " kcal e ora l'obiettivo è "
                + kcal(in.targetKcal()) + ": rigeneralo per aggiornare le porzioni.");
        }
        return new CheckIn(in.weekStart(), in.weekStart().plusDays(6), weight, nutrition, training, targets, menuOutdated,
            highlights, suggestions.size() > MAX_SUGGESTIONS ? suggestions.subList(0, MAX_SUGGESTIONS) : suggestions);
    }

    private static BigDecimal mean(List<Double> values) {
        if (values == null || values.isEmpty()) return null;
        return BigDecimal.valueOf(values.stream().mapToDouble(Double::doubleValue).average().orElse(0)).setScale(2, RoundingMode.HALF_UP);
    }

    static String kg(double v) {
        return String.format(Locale.ITALIAN, "%.1f", Math.abs(v));
    }

    static String kcal(int v) {
        return String.format(Locale.ITALIAN, "%,d", v);
    }
}
