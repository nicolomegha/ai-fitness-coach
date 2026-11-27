package com.aifitness.coach;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Rende i dati dell'utente come testo semplice, per il contesto della chat con il modello AI. */
public final class CoachPrompt {

    /** Ultime misurazioni inviate: bastano per l'andamento e tengono la richiesta sotto i limiti di token di Groq. */
    static final int MAX_ROWS = 40;

    private static final Map<String, String> GOALS = Map.of(
        "WEIGHT_LOSS", "perdere peso",
        "MAINTENANCE", "mantenersi",
        "MUSCLE_GAIN", "aumentare massa muscolare");
    private static final Map<String, String> LEVELS = Map.of(
        "BEGINNER", "principiante",
        "INTERMEDIATE", "intermedio",
        "ADVANCED", "avanzato");

    private CoachPrompt() {}

    public static String render(CoachInput in) {
        StringBuilder sb = new StringBuilder();
        sb.append("Data di oggi: ").append(in.today()).append("\n\n");
        sb.append("Profilo:\n");
        sb.append("- età: ").append(in.age()).append(" anni\n");
        sb.append("- altezza: ").append(in.heightCm()).append(" cm\n");
        sb.append("- peso attuale: ").append(fmt(in.weightKg())).append(" kg\n");
        sb.append("- obiettivo: ").append(GOALS.getOrDefault(in.goal(), in.goal())).append("\n");
        sb.append("- esperienza: ").append(LEVELS.getOrDefault(in.experienceLevel(), in.experienceLevel())).append("\n");
        sb.append("- allenamenti a settimana: ").append(in.trainingDaysPerWeek()).append("\n\n");

        List<CoachInput.Point> all = in.measurements();
        List<CoachInput.Point> rows = all.size() > MAX_ROWS ? all.subList(all.size() - MAX_ROWS, all.size()) : all;
        sb.append("Misurazioni recenti (").append(rows.size()).append(", dalla più vecchia; '-' = non misurato):\n");
        if (rows.isEmpty()) {
            sb.append("nessuna\n");
        } else {
            sb.append("data | peso kg | vita cm | fianchi cm | petto cm\n");
            for (CoachInput.Point m : rows) {
                sb.append(m.date()).append(" | ")
                    .append(fmt(m.weightKg())).append(" | ")
                    .append(fmt(m.waistCm())).append(" | ")
                    .append(fmt(m.hipCm())).append(" | ")
                    .append(fmt(m.chestCm())).append("\n");
            }
        }
        if (in.nutrition() != null) renderNutrition(sb, in.nutrition());
        if (in.training() != null) renderTraining(sb, in.training());
        return sb.toString();
    }

    private static void renderNutrition(StringBuilder sb, CoachInput.Nutrition n) {
        sb.append("\nAlimentazione:\n");
        if (n.targetKcal() != null) {
            sb.append("- obiettivi giornalieri dell'app: ").append(n.targetKcal()).append(" kcal, ")
                .append(n.targetProteinG()).append(" g di proteine; fabbisogno ").append(n.tdeeKcal()).append(" kcal (")
                .append("OBSERVED".equals(n.tdeeSource()) ? "osservato dai pasti registrati e dal peso" : "stimato con la formula")
                .append(")\n");
        } else {
            sb.append("- obiettivi giornalieri non disponibili (profilo incompleto)\n");
        }
        if (n.loggedDays() == 0) {
            sb.append("- nessun giorno registrato nel diario negli ultimi ").append(n.windowDays()).append(" giorni\n");
        } else {
            sb.append("- diario: ").append(n.loggedDays()).append(" giorni registrati su ").append(n.windowDays())
                .append("; media ").append(num(n.avgKcal())).append(" kcal, proteine ").append(num(n.avgProteinG()))
                .append(" g, carboidrati ").append(num(n.avgCarbsG())).append(" g, grassi ").append(num(n.avgFatG()))
                .append(" g al giorno\n");
        }
    }

    private static void renderTraining(StringBuilder sb, CoachInput.Training t) {
        sb.append("\nAllenamenti:\n");
        sb.append("- media ultime ").append(t.weeks()).append(" settimane: ").append(num(t.avgSessionsPerWeek()))
            .append(" a settimana").append(t.targetPerWeek() != null ? " (obiettivo " + t.targetPerWeek() + ")" : "").append("\n");
        sb.append("- questa settimana: ").append(t.sessionsThisWeek()).append(" allenamenti");
        if (t.planSessions() > 0) {
            sb.append("; sessioni del piano fatte ").append(t.planDoneThisWeek()).append(" su ").append(t.planSessions());
        } else {
            sb.append("; nessun piano attivo");
        }
        sb.append("\n");
        sb.append("- ultimo allenamento: ").append(t.lastWorkout() == null ? "nessuno nelle ultime settimane" : t.lastWorkout())
            .append("\n");
        for (CoachInput.Lift l : t.lifts()) {
            sb.append("- ").append(l.name()).append(": massimale stimato da ").append(num(l.fromKg())).append(" a ")
                .append(num(l.toKg())).append(" kg nelle ultime 6 settimane\n");
        }
    }

    private static String num(double v) {
        return BigDecimal.valueOf(v).setScale(1, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static String fmt(BigDecimal value) {
        return value == null ? "-" : value.stripTrailingZeros().toPlainString();
    }
}
