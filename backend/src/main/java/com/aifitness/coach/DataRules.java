package com.aifitness.coach;

import static com.aifitness.coach.RuleBasedCoachClient.num;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Regole del coach su diario alimentare e allenamenti: confrontano i dati registrati con gli
 * obiettivi dell'app. I suggerimenti basati sui dati vengono prima di quelli generici sul peso.
 */
final class DataRules {

    static final int MAX_SUGGESTIONS = 4;
    /** Giorni registrati necessari per giudicare l'alimentazione. */
    static final int MIN_LOGGED_DAYS = 3;
    static final double PROTEIN_LOW = 0.85;

    /** Titoli dei suggerimenti generici che diventano superflui se c'è già un consiglio basato sui pasti. */
    private static final Set<String> GENERIC_EATING = Set.of(
        "Proteine a ogni pasto", "Aumenta un po' le porzioni", "Mangia a sufficienza", "Aumento più graduale");

    private DataRules() {}

    static List<String> observations(CoachInput in) {
        List<String> obs = new ArrayList<>();
        CoachInput.Nutrition n = in.nutrition();
        if (n != null && n.loggedDays() >= MIN_LOGGED_DAYS) {
            String target = n.targetKcal() == null ? ""
                : " (obiettivo " + n.targetKcal() + " kcal e " + n.targetProteinG() + " g)";
            obs.add("Alimentazione: in media " + num(Math.round(n.avgKcal())) + " kcal e " + num(Math.round(n.avgProteinG()))
                + " g di proteine nei " + n.loggedDays() + " giorni registrati dell'ultima settimana" + target + ".");
        }
        CoachInput.Training t = in.training();
        if (t != null && (t.lastWorkout() != null || t.sessionsThisWeek() > 0)) {
            obs.add("Allenamenti: in media " + num(t.avgSessionsPerWeek()) + " a settimana nell'ultimo mese"
                + (t.targetPerWeek() != null ? " (obiettivo " + t.targetPerWeek() + ")" : "") + ", "
                + t.sessionsThisWeek() + " questa settimana.");
            t.lifts().stream().limit(2).forEach(l -> obs.add(l.name() + ": massimale stimato da " + num(l.fromKg()) + " a "
                + num(l.toKg()) + " kg nelle ultime settimane."));
        }
        return obs;
    }

    static List<CoachAdvice.Suggestion> suggestions(CoachInput in) {
        List<CoachAdvice.Suggestion> s = new ArrayList<>();
        nutrition(in, s);
        training(in, s);
        return s;
    }

    private static void nutrition(CoachInput in, List<CoachAdvice.Suggestion> s) {
        CoachInput.Nutrition n = in.nutrition();
        if (n == null) return;
        if (n.loggedDays() < MIN_LOGGED_DAYS) {
            s.add(tip("Registra i pasti",
                "Segna quello che mangi almeno 3-4 giorni a settimana"
                    + (n.targetKcal() != null ? ": così posso confrontarlo con le tue " + n.targetKcal() + " kcal giornaliere." : ".")));
            return;
        }
        if (n.targetKcal() == null) return;

        double diff = n.avgKcal() - n.targetKcal();
        double pct = diff / n.targetKcal();
        String avg = num(Math.round(n.avgKcal())) + " kcal";
        switch (in.goal()) {
            case "WEIGHT_LOSS" -> {
                if (pct > 0.10) {
                    s.add(tip("Calorie sopra l'obiettivo", "In media " + avg + ", circa " + num(Math.round(diff))
                        + " in più delle " + n.targetKcal() + " previste: riduci le porzioni dei piatti più calorici e i condimenti."));
                } else if (pct < -0.25) {
                    s.add(tip("Non scendere troppo", "In media " + avg + ", molto sotto le " + n.targetKcal()
                        + " previste: controlla di segnare tutto e non tagliare troppo, per non perdere muscoli ed energia."));
                }
            }
            case "MUSCLE_GAIN" -> {
                if (pct < -0.10) {
                    s.add(tip("Mangia di più", "In media " + avg + ", circa " + num(Math.round(-diff)) + " in meno delle "
                        + n.targetKcal() + " che servono per crescere: aggiungi uno spuntino o porzioni un po' più grandi."));
                } else if (pct > 0.15) {
                    s.add(tip("Surplus troppo ampio", "In media " + avg + ", oltre le " + n.targetKcal()
                        + " previste: un surplus più piccolo limita l'aumento di grasso."));
                }
            }
            default -> {
                if (Math.abs(pct) > 0.15) {
                    s.add(tip(pct > 0 ? "Calorie sopra il mantenimento" : "Calorie sotto il mantenimento",
                        "In media " + avg + " contro le " + n.targetKcal() + " del tuo obiettivo: "
                            + (pct > 0 ? "riduci un po' le porzioni." : "aggiungi un piccolo pasto.")));
                }
            }
        }
        if (n.targetProteinG() != null && n.avgProteinG() < PROTEIN_LOW * n.targetProteinG()) {
            s.add(tip("Più proteine", "In media " + num(Math.round(n.avgProteinG())) + " g su " + n.targetProteinG()
                + ": aggiungi una fonte proteica (yogurt greco, legumi, uova, carne o pesce) ai pasti che ne sono privi."));
        }
    }

    private static void training(CoachInput in, List<CoachAdvice.Suggestion> s) {
        CoachInput.Training t = in.training();
        if (t == null || t.targetPerWeek() == null || t.targetPerWeek() < 1) return;

        if (t.lastWorkout() == null && t.sessionsThisWeek() == 0) {
            s.add(t.planSessions() == 0
                ? tip("Crea il tuo piano", "Nella sezione Allenamenti genera un piano da " + t.targetPerWeek()
                    + (t.targetPerWeek() == 1 ? " sessione" : " sessioni") + " a settimana e registra ogni allenamento: così vedrai i progressi.")
                : tip("Inizia il piano", "Hai un piano da " + t.planSessions() + " sessioni: comincia dalla prima e registrala, "
                    + "così posso seguire i tuoi progressi."));
            return;
        }
        if (t.avgSessionsPerWeek() < t.targetPerWeek() - 0.5) {
            s.add(tip("Più costanza", "Nell'ultimo mese " + num(t.avgSessionsPerWeek()) + " allenamenti a settimana su "
                + t.targetPerWeek() + " previsti: fissa giorni e orari in calendario, anche sessioni brevi contano."));
        }
        boolean lateInWeek = in.today().getDayOfWeek().compareTo(DayOfWeek.FRIDAY) >= 0;
        int missing = t.planSessions() - t.planDoneThisWeek();
        if (t.planSessions() > 0 && missing > 0 && lateInWeek) {
            s.add(tip("Completa la settimana", missing == 1 ? "Manca una sessione del piano: se riesci, falla entro domenica."
                : "Mancano " + missing + " sessioni del piano: scegli le più importanti per i prossimi giorni, senza accumularle."));
        }
        boolean declining = !t.lifts().isEmpty() && t.lifts().stream().allMatch(l -> l.toKg() < l.fromKg());
        if (declining) {
            s.add(tip("Cura il recupero", "I carichi stanno calando: controlla sonno, calorie e giorni di riposo prima di spingere di più."));
        }
    }

    /** Prima i suggerimenti basati sui dati, poi quelli generici; senza doppioni, al massimo quattro. */
    static List<CoachAdvice.Suggestion> merge(List<CoachAdvice.Suggestion> data, List<CoachAdvice.Suggestion> generic) {
        boolean eatingCovered = data.stream().anyMatch(d -> Set.of("Calorie sopra l'obiettivo", "Non scendere troppo",
            "Mangia di più", "Surplus troppo ampio", "Più proteine").contains(d.title()));
        Map<String, CoachAdvice.Suggestion> out = new LinkedHashMap<>();
        for (CoachAdvice.Suggestion d : data) out.putIfAbsent(d.title(), d);
        for (CoachAdvice.Suggestion g : generic) {
            if (eatingCovered && GENERIC_EATING.contains(g.title())) continue;
            out.putIfAbsent(g.title(), g);
        }
        return out.values().stream().limit(MAX_SUGGESTIONS).toList();
    }

    private static CoachAdvice.Suggestion tip(String title, String detail) {
        return new CoachAdvice.Suggestion(title, detail);
    }
}
