package com.aifitness.training;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.aifitness.training.TrainingDtos.SetResponse;

/**
 * Suggerimento per la prossima sessione con la "doppia progressione": si sale di ripetizioni dentro l'intervallo del
 * piano e, quando tutte le serie arrivano al limite alto, si aumenta il carico ripartendo dal limite basso.
 * A corpo libero si aggiungono ripetizioni; negli esercizi a tempo qualche secondo.
 */
public final class Progression {

    private static final Pattern RANGE = Pattern.compile("^\\s*(\\d{1,3})\\s*(?:[-–]\\s*(\\d{1,3}))?\\s*(s|sec|secondi)?\\b.*$");

    private Progression() {
    }

    /** @param weightKg carico consigliato; reps o durationSec obiettivo per serie; text spiegazione per l'utente */
    public record Suggestion(BigDecimal weightKg, Integer reps, Integer durationSec, String text) {}

    /** Intervallo dal testo del piano: "8-12" → 8..12, "10" → 10..10, "30-45 s" → secondi. */
    record Range(int low, int high, boolean seconds) {}

    static Range parse(String reps) {
        if (reps == null) return null;
        Matcher m = RANGE.matcher(reps.toLowerCase());
        if (!m.matches()) return null;
        int low = Integer.parseInt(m.group(1));
        int high = m.group(2) == null ? low : Integer.parseInt(m.group(2));
        if (high < low || low == 0) return null;
        boolean seconds = m.group(3) != null;
        // "20 min", "5 giri", "50 m": non sono ripetizioni né secondi.
        if (!seconds && !reps.trim().matches("^\\d{1,3}\\s*(?:[-–]\\s*\\d{1,3})?(\\s+(per lato|rip\\.?|ripetizioni))?$")) return null;
        return new Range(low, high, seconds);
    }

    /**
     * @param type     STRENGTH, BODYWEIGHT o CARDIO (dal catalogo; null per esercizi personalizzati)
     * @param planReps ripetizioni o durata del piano
     * @param last     serie dell'ultima volta (vuoto se mai fatto)
     */
    public static Suggestion suggest(String type, String planReps, List<SetResponse> last) {
        Range range = parse(planReps);
        if (range == null) return null;
        List<SetResponse> sets = last == null ? List.of() : last;

        if (range.seconds()) {
            List<Integer> durations = sets.stream().map(SetResponse::durationSec).filter(Objects::nonNull).toList();
            if (durations.isEmpty()) return new Suggestion(null, null, range.low(), "Prima volta: tieni " + range.low() + " secondi per serie.");
            int min = durations.stream().mapToInt(Integer::intValue).min().orElse(range.low());
            int target = min >= range.high() ? range.high() + 5 : Math.min(range.high(), Math.max(range.low(), min + 5));
            return new Suggestion(null, null, target, min >= range.high()
                ? "Hai tenuto " + range.high() + " s in tutte le serie: prova " + target + " s."
                : "La volta scorsa minimo " + min + " s: oggi prova " + target + " s per serie.");
        }

        List<SetResponse> work = sets.stream().filter(s -> s.reps() != null).toList();
        if (work.isEmpty()) {
            return new Suggestion(null, range.low(), null, "STRENGTH".equals(type)
                ? "Prima volta: scegli un carico con cui fai " + range.low() + "-" + range.high() + " ripetizioni lasciandone 1-2 di margine."
                : "Prima volta: punta a " + range.low() + "-" + range.high() + " ripetizioni con buona tecnica.");
        }

        BigDecimal top = work.stream().map(SetResponse::weightKg).filter(Objects::nonNull).max(BigDecimal::compareTo).orElse(null);
        boolean loaded = top != null && top.signum() > 0;
        List<SetResponse> atTop = loaded ? work.stream().filter(s -> s.weightKg() != null && s.weightKg().compareTo(top) == 0).toList() : work;
        int minReps = atTop.stream().mapToInt(SetResponse::reps).min().orElse(0);
        boolean allAtHigh = atTop.stream().allMatch(s -> s.reps() >= range.high());

        if (!loaded) {
            if (allAtHigh) {
                return new Suggestion(null, range.high(), null, "Hai fatto " + range.high() + " ripetizioni in tutte le serie: "
                    + "rendi l'esercizio più difficile (variante più dura o un po' di zavorra) e riparti da " + range.low() + ".");
            }
            int target = Math.min(range.high(), Math.max(range.low(), minReps + 1));
            return new Suggestion(null, target, null, "La volta scorsa minimo " + minReps + " ripetizioni: oggi punta a " + target + ".");
        }

        String w = kg(top);
        if (allAtHigh) {
            BigDecimal next = top.add(top.compareTo(BigDecimal.valueOf(20)) < 0 ? BigDecimal.ONE : new BigDecimal("2.5"));
            return new Suggestion(next, range.low(), null,
                "Tutte le serie a " + range.high() + " con " + w + " kg: oggi sali a " + kg(next) + " kg e riparti da " + range.low() + " ripetizioni.");
        }
        if (minReps < range.low() - 1) {
            return new Suggestion(top, range.low(), null,
                "Resta a " + w + " kg finché non arrivi ad almeno " + range.low() + " ripetizioni in ogni serie.");
        }
        int target = Math.min(range.high(), Math.max(range.low(), minReps + 1));
        return new Suggestion(top, target, null, "Stesso carico (" + w + " kg), una ripetizione in più: punta a " + target + " per serie.");
    }

    static String kg(BigDecimal v) {
        return v.setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ',');
    }
}
