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
            return sb.toString();
        }
        sb.append("data | peso kg | vita cm | fianchi cm | petto cm\n");
        for (CoachInput.Point m : rows) {
            sb.append(m.date()).append(" | ")
                .append(fmt(m.weightKg())).append(" | ")
                .append(fmt(m.waistCm())).append(" | ")
                .append(fmt(m.hipCm())).append(" | ")
                .append(fmt(m.chestCm())).append("\n");
        }
        return sb.toString();
    }

    private static String fmt(BigDecimal value) {
        return value == null ? "-" : value.stripTrailingZeros().toPlainString();
    }
}
