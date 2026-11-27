package com.aifitness.coach;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Component;

/**
 * Coach gratuito a regole: nessun servizio esterno, risposte immediate e prevedibili.
 * Stima l'andamento del peso con una retta di regressione e lo confronta con l'obiettivo.
 */
@Component
public class RuleBasedCoachClient implements CoachClient {

    static final String MODEL = "rules-v1";

    /** Finestra preferita per l'andamento; se i dati sono troppo pochi si usa tutto lo storico ricevuto. */
    private static final int TREND_DAYS = 28;
    /** Intervallo minimo tra prima e ultima pesata per parlare di andamento. */
    private static final int MIN_SPAN_DAYS = 7;
    /** Sotto questa soglia (kg/settimana) il peso si considera stabile. */
    private static final double STABLE_KG_WEEK = 0.1;
    /** Oltre questa variazione settimanale (% del peso) scatta l'avvertenza, se l'andamento copre almeno 2 settimane. */
    private static final double CAUTION_PCT_WEEK = 1.0;
    private static final double MAX_GAIN_PCT_WEEK = 0.5;

    @Override
    public boolean hasCost() {
        return false;
    }

    @Override
    public Result generate(CoachInput in) {
        Trend trend = trend(in);
        double weight = trend != null ? trend.last : in.weightKg().doubleValue();
        double pctWeek = trend != null ? trend.kgPerWeek / weight * 100 : 0;

        String summary = summary(in.goal(), trend, pctWeek);
        List<String> observations = new ArrayList<>(observations(in, trend));
        observations.addAll(DataRules.observations(in));
        List<CoachAdvice.Suggestion> suggestions = DataRules.merge(DataRules.suggestions(in), suggestions(in, trend, pctWeek));
        String caution = caution(in, trend, pctWeek, weight);

        return new Result(new CoachAdvice(summary, observations, suggestions, caution), MODEL);
    }

    // ------------------------------------------------------------------ andamento

    /** Andamento del peso: pendenza della retta di regressione, in kg a settimana. */
    record Trend(double kgPerWeek, double first, double last, long spanDays, int count, Double waistChange) {}

    static Trend trend(CoachInput in) {
        List<CoachInput.Point> recent = in.measurements().stream()
            .filter(p -> !p.date().isBefore(in.today().minusDays(TREND_DAYS)))
            .toList();
        Trend t = trendOf(recent);
        return t != null ? t : trendOf(in.measurements());
    }

    private static Trend trendOf(List<CoachInput.Point> points) {
        List<CoachInput.Point> weights = points.stream().filter(p -> p.weightKg() != null).toList();
        if (weights.size() < 2) return null;
        LocalDate start = weights.get(0).date();
        long span = ChronoUnit.DAYS.between(start, weights.get(weights.size() - 1).date());
        if (span < MIN_SPAN_DAYS) return null;

        // Regressione lineare: x = giorni dalla prima pesata, y = peso.
        double n = weights.size(), sx = 0, sy = 0, sxx = 0, sxy = 0;
        for (CoachInput.Point p : weights) {
            double x = ChronoUnit.DAYS.between(start, p.date());
            double y = p.weightKg().doubleValue();
            sx += x; sy += y; sxx += x * x; sxy += x * y;
        }
        double slopePerDay = (n * sxy - sx * sy) / (n * sxx - sx * sx);

        List<CoachInput.Point> waists = points.stream().filter(p -> p.waistCm() != null).toList();
        Double waistChange = waists.size() >= 2
            ? waists.get(waists.size() - 1).waistCm().subtract(waists.get(0).waistCm()).doubleValue()
            : null;

        return new Trend(
            slopePerDay * 7,
            weights.get(0).weightKg().doubleValue(),
            weights.get(weights.size() - 1).weightKg().doubleValue(),
            span,
            weights.size(),
            waistChange);
    }

    // ------------------------------------------------------------------ testi

    private static String summary(String goal, Trend t, double pctWeek) {
        if (t == null) {
            return "Servono almeno due pesate a una settimana di distanza per valutare l'andamento: intanto ecco da dove partire.";
        }
        double rate = t.kgPerWeek;
        return switch (goal) {
            case "WEIGHT_LOSS" -> rate <= -STABLE_KG_WEEK
                ? (pctWeek < -CAUTION_PCT_WEEK
                    ? "Stai perdendo peso molto in fretta: meglio rallentare un po'."
                    : "Stai perdendo peso con un ritmo graduale: è la strada giusta per il tuo obiettivo.")
                : rate < STABLE_KG_WEEK
                    ? "Il peso è stabile: per scendere bastano piccoli aggiustamenti quotidiani."
                    : "Il peso sta salendo, al contrario del tuo obiettivo: vediamo cosa cambiare.";
            case "MUSCLE_GAIN" -> rate >= STABLE_KG_WEEK
                ? (pctWeek > MAX_GAIN_PCT_WEEK
                    ? "Il peso sale velocemente: per mettere su muscoli senza troppo grasso conviene un ritmo più lento."
                    : "Il peso sale in modo graduale, come serve per aumentare massa.")
                : rate > -STABLE_KG_WEEK
                    ? "Il peso è fermo: per crescere servono un piccolo surplus e carichi in aumento."
                    : "Il peso sta scendendo, mentre il tuo obiettivo è aumentare massa.";
            default -> Math.abs(rate) <= 2 * STABLE_KG_WEEK
                ? "Il peso è stabile: stai mantenendo bene."
                : "Il peso si sta spostando di " + signed(rate) + " kg a settimana: per mantenerti conviene correggere la rotta.";
        };
    }

    private static List<String> observations(CoachInput in, Trend t) {
        List<String> obs = new ArrayList<>();
        if (t != null) {
            long weeks = Math.max(1, Math.round(t.spanDays / 7.0));
            obs.add("In media " + signed(t.kgPerWeek) + " kg a settimana nelle ultime " + weeks
                + (weeks == 1 ? " settimana" : " settimane") + " (da " + num(t.first) + " a " + num(t.last) + " kg).");
            if (t.waistChange != null) {
                obs.add("Girovita " + signed(t.waistChange) + " cm nello stesso periodo.");
            }
        }

        List<CoachInput.Point> all = in.measurements();
        if (all.isEmpty()) {
            obs.add("Nessuna misurazione negli ultimi 90 giorni.");
        } else {
            long last30 = all.stream().filter(p -> !p.date().isBefore(in.today().minusDays(30))).count();
            long daysAgo = ChronoUnit.DAYS.between(all.get(all.size() - 1).date(), in.today());
            String when = daysAgo <= 0 ? "oggi" : daysAgo == 1 ? "ieri" : daysAgo + " giorni fa";
            obs.add(last30 + (last30 == 1 ? " misurazione" : " misurazioni") + " negli ultimi 30 giorni; l'ultima " + when + ".");
        }

        if (obs.size() < 2) {
            obs.add("Obiettivo impostato: " + goalLabel(in.goal()) + ", " + in.trainingDaysPerWeek()
                + (in.trainingDaysPerWeek() == 1 ? " allenamento" : " allenamenti") + " a settimana.");
        }
        return obs;
    }

    private static List<CoachAdvice.Suggestion> suggestions(CoachInput in, Trend t, double pctWeek) {
        List<CoachAdvice.Suggestion> s = new ArrayList<>();
        List<CoachInput.Point> all = in.measurements();
        long last30 = all.stream().filter(p -> !p.date().isBefore(in.today().minusDays(30))).count();
        long daysSinceLast = all.isEmpty() ? Long.MAX_VALUE
            : ChronoUnit.DAYS.between(all.get(all.size() - 1).date(), in.today());

        if (t == null || last30 < 3 || daysSinceLast > 10) {
            s.add(tip("Pesati con regolarità",
                "1-2 volte a settimana, alla stessa ora e a digiuno: così l'andamento diventa affidabile."));
        }

        double rate = t != null ? t.kgPerWeek : 0;
        switch (in.goal()) {
            case "WEIGHT_LOSS" -> {
                if (t != null && pctWeek < -CAUTION_PCT_WEEK) {
                    s.add(tip("Rallenta il ritmo",
                        "Un calo più graduale, intorno allo 0,5% del peso a settimana, è più sostenibile e protegge i muscoli."));
                } else {
                    s.add(tip("Muoviti di più ogni giorno",
                        "Aggiungi una camminata di 20-30 minuti o qualche migliaio di passi in più: è il modo più semplice per consumare di più."));
                }
                s.add(tip("Proteine a ogni pasto",
                    "Una fonte di proteine a ogni pasto aiuta la sazietà e a preservare la massa muscolare mentre perdi peso."));
            }
            case "MUSCLE_GAIN" -> {
                s.add(tip("Aumenta i carichi gradualmente",
                    "Annota pesi e ripetizioni e prova ad aggiungere un po' di carico o una ripetizione ogni settimana."));
                if (t != null && pctWeek > MAX_GAIN_PCT_WEEK) {
                    s.add(tip("Aumento più graduale",
                        "Se il peso sale più dello 0,5% a settimana, una parte è probabilmente grasso: riduci leggermente le porzioni."));
                } else if (t != null && rate <= -STABLE_KG_WEEK) {
                    s.add(tip("Aumenta un po' le porzioni",
                        "Il peso sta scendendo: per costruire muscolo serve mangiare un po' di più, con proteine a ogni pasto."));
                } else {
                    s.add(tip("Mangia a sufficienza",
                        "Per crescere servono un leggero surplus e proteine distribuite nella giornata; se il peso è fermo, aumenta un po' le porzioni."));
                }
            }
            default -> {
                if (t != null && Math.abs(rate) > 2 * STABLE_KG_WEEK) {
                    s.add(tip("Correggi la deriva",
                        "Rivedi porzioni e movimento delle ultime settimane prima che la variazione cresca."));
                } else {
                    s.add(tip("Mantieni la routine",
                        "Continua con gli orari di allenamento, sonno e pasti che stanno funzionando."));
                }
                s.add(tip("Varia l'allenamento",
                    "Cambiare esercizi o intensità ogni 4-6 settimane mantiene lo stimolo e la motivazione."));
            }
        }

        if (in.trainingDaysPerWeek() < 2) {
            s.add(tip("Aggiungi una sessione",
                "Con almeno 2 allenamenti a settimana i progressi arrivano più in fretta: anche 30 minuti bastano."));
        } else if ("BEGINNER".equals(in.experienceLevel())) {
            s.add(tip("Prima la tecnica",
                "Da principiante conta più eseguire bene i movimenti che spingere sui carichi: valuta qualche sessione con un istruttore."));
        } else if ("ADVANCED".equals(in.experienceLevel())) {
            s.add(tip("Pianifica i cicli",
                "Alterna settimane più intense a settimane di scarico per continuare a progredire senza sovraccarichi."));
        }

        boolean noWaist = all.stream().noneMatch(p -> p.waistCm() != null);
        if (noWaist) {
            s.add(tip("Misura anche il girovita",
                "La bilancia non distingue grasso e muscoli: il girovita aiuta a capire cosa sta cambiando davvero."));
        }
        return s;
    }

    private static String caution(CoachInput in, Trend t, double pctWeek, double weight) {
        List<String> parts = new ArrayList<>();
        if (t != null && t.spanDays >= 14 && Math.abs(pctWeek) > CAUTION_PCT_WEEK) {
            parts.add("Il tuo peso sta cambiando di circa " + num(Math.abs(pctWeek))
                + "% a settimana, più dell'1% consigliato: se non è voluto o se ti senti stanco, parlane con un medico.");
        }
        double heightM = in.heightCm() / 100.0;
        double bmi = weight / (heightM * heightM);
        if ("WEIGHT_LOSS".equals(in.goal()) && bmi < 18.5) {
            parts.add("Il tuo indice di massa corporea è sotto 18,5: prima di continuare a perdere peso confrontati con un medico.");
        }
        return String.join(" ", parts);
    }

    // ------------------------------------------------------------------ formattazione

    private static CoachAdvice.Suggestion tip(String title, String detail) {
        return new CoachAdvice.Suggestion(title, detail);
    }

    private static String goalLabel(String goal) {
        return switch (goal) {
            case "WEIGHT_LOSS" -> "perdere peso";
            case "MUSCLE_GAIN" -> "aumentare massa";
            default -> "mantenersi";
        };
    }

    static String num(double value) {
        String s = String.format(Locale.ITALY, "%.1f", value);
        return s.endsWith(",0") ? s.substring(0, s.length() - 2) : s;
    }

    /** Numero con segno: "+0,4", "−0,6" (vero segno meno), "0". */
    static String signed(double value) {
        String n = num(Math.abs(value));
        if (n.equals("0")) return "0";
        return (value < 0 ? "−" : "+") + n;
    }
}
