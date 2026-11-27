package com.aifitness.training;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.aifitness.training.PlanContent.PlanExercise;
import com.aifitness.training.PlanContent.Session;

/**
 * Piano settimanale a regole: gratuito, immediato, sempre disponibile (anche senza chiave Groq).
 * La struttura dipende dai giorni (full body fino a 3, upper/lower a 4, push/pull/legs da 5),
 * il volume dall'esperienza, ripetizioni e recuperi dall'obiettivo.
 */
@Component
public class RulePlanGenerator {

    public record Input(int days, String goal, String level) {}

    private record Template(String name, String focus, List<String> exercises) {}

    // Esercizi in ordine di priorità: i principianti fanno i primi, gli avanzati tutti. L'ultimo è per il core.
    private static final Template FULL_A = new Template("Full body A", "Tutto il corpo",
        List.of("squat", "bench-press", "barbell-row", "romanian-deadlift", "overhead-press", "plank"));
    private static final Template FULL_B = new Template("Full body B", "Tutto il corpo",
        List.of("deadlift", "incline-dumbbell-press", "pull-up", "lunge", "lateral-raise", "dead-bug"));
    private static final Template FULL_C = new Template("Full body C", "Tutto il corpo",
        List.of("leg-press", "dumbbell-bench-press", "seated-cable-row", "hip-thrust", "dumbbell-shoulder-press", "side-plank"));
    private static final Template UPPER_A = new Template("Parte alta A", "Petto, schiena, spalle, braccia",
        List.of("bench-press", "barbell-row", "overhead-press", "lat-pulldown", "biceps-curl", "triceps-pushdown"));
    private static final Template LOWER_A = new Template("Parte bassa A", "Gambe, glutei e core",
        List.of("squat", "romanian-deadlift", "leg-press", "leg-curl", "calf-raise", "plank"));
    private static final Template UPPER_B = new Template("Parte alta B", "Petto, schiena, spalle, braccia",
        List.of("incline-dumbbell-press", "seated-cable-row", "dumbbell-shoulder-press", "pull-up", "hammer-curl",
            "overhead-triceps-extension"));
    private static final Template LOWER_B = new Template("Parte bassa B", "Gambe, glutei e core",
        List.of("deadlift", "bulgarian-split-squat", "hip-thrust", "leg-extension", "calf-raise", "hanging-leg-raise"));
    private static final Template PUSH = new Template("Spinta", "Petto, spalle e tricipiti",
        List.of("bench-press", "incline-dumbbell-press", "overhead-press", "lateral-raise", "triceps-pushdown", "chest-fly"));
    private static final Template PULL = new Template("Trazione", "Schiena, deltoidi posteriori e bicipiti",
        List.of("barbell-row", "lat-pulldown", "seated-cable-row", "face-pull", "biceps-curl", "hammer-curl"));
    private static final Template LEGS = new Template("Gambe", "Gambe, glutei e core",
        List.of("squat", "romanian-deadlift", "leg-press", "leg-curl", "calf-raise", "hanging-leg-raise"));
    private static final Template RECOVERY = new Template("Recupero attivo", "Movimento leggero",
        List.of("walking", "dead-bug", "side-plank"));

    /** Varianti più semplici da imparare per chi inizia. */
    private static final Map<String, String> BEGINNER_SWAP = Map.ofEntries(
        Map.entry("squat", "goblet-squat"),
        Map.entry("bench-press", "chest-press"),
        Map.entry("deadlift", "romanian-deadlift"),
        Map.entry("barbell-row", "seated-cable-row"),
        Map.entry("overhead-press", "dumbbell-shoulder-press"),
        Map.entry("pull-up", "lat-pulldown"),
        Map.entry("bulgarian-split-squat", "lunge"),
        Map.entry("hanging-leg-raise", "crunch"));

    private static final List<String> COMPOUND = List.of("squat", "goblet-squat", "deadlift", "bench-press", "barbell-row",
        "overhead-press", "romanian-deadlift", "leg-press", "pull-up", "chest-press", "incline-dumbbell-press");

    private final ExerciseCatalog catalog;

    public RulePlanGenerator(ExerciseCatalog catalog) {
        this.catalog = catalog;
    }

    public PlanContent generate(Input in) {
        List<Template> week = switch (Math.max(1, Math.min(7, in.days()))) {
            case 1 -> List.of(FULL_A);
            case 2 -> List.of(FULL_A, FULL_B);
            case 3 -> List.of(FULL_A, FULL_B, FULL_C);
            case 4 -> List.of(UPPER_A, LOWER_A, UPPER_B, LOWER_B);
            case 5 -> List.of(UPPER_A, LOWER_A, PUSH, PULL, LEGS);
            case 6 -> List.of(PUSH, PULL, LEGS, UPPER_B, LOWER_B, FULL_C);
            default -> List.of(PUSH, PULL, LEGS, UPPER_B, LOWER_B, FULL_C, RECOVERY);
        };
        boolean beginner = "BEGINNER".equals(in.level());
        int count = switch (in.level()) {
            case "BEGINNER" -> 4;
            case "ADVANCED" -> 6;
            default -> 5;
        };

        List<Session> sessions = new ArrayList<>();
        for (int i = 0; i < week.size(); i++) {
            Template t = week.get(i);
            List<String> keys = new ArrayList<>(t == RECOVERY ? t.exercises() : t.exercises().subList(0, count - 1));
            if (t != RECOVERY) keys.add(t.exercises().get(t.exercises().size() - 1)); // il core resta sempre
            List<PlanExercise> exercises = new ArrayList<>();
            for (String key : keys) {
                String k = beginner ? BEGINNER_SWAP.getOrDefault(key, key) : key;
                if (exercises.stream().anyMatch(e -> e.exerciseKey().equals(k))) continue; // evita doppioni dopo le sostituzioni
                exercises.add(exercise(k, in, t == RECOVERY));
            }
            if ("WEIGHT_LOSS".equals(in.goal()) && t != RECOVERY) {
                exercises.add(new PlanExercise("cycling", name("cycling"), 1, "15-20 min", 0,
                    "Ritmo moderato: riesci a parlare ma non a cantare."));
            }
            sessions.add(new Session(i + 1, t.name(), t.focus(), exercises));
        }

        return new PlanContent(title(in), summary(in, week.size()), sessions, tips(in));
    }

    private PlanExercise exercise(String key, Input in, boolean recovery) {
        String type = catalog.find(key).orElseThrow().type();
        if (recovery) {
            return "walking".equals(key)
                ? new PlanExercise(key, name(key), 1, "30-40 min", 0, "Passo svelto, all'aperto se puoi.")
                : new PlanExercise(key, name(key), 2, "30 s", 30, null);
        }
        if ("CARDIO".equals(type)) { // plank e simili: a tempo
            return new PlanExercise(key, name(key), 3, "BEGINNER".equals(in.level()) ? "20-30 s" : "30-45 s", 45, null);
        }
        int sets = "ADVANCED".equals(in.level()) ? 4 : 3;
        boolean heavy = COMPOUND.contains(key) && !"BEGINNER".equals(in.level());
        return switch (in.goal()) {
            case "MUSCLE_GAIN" -> heavy
                ? new PlanExercise(key, name(key), sets, "6-8", 120, "Carico impegnativo, tecnica pulita.")
                : new PlanExercise(key, name(key), sets, "8-12", 90, null);
            case "WEIGHT_LOSS" -> new PlanExercise(key, name(key), sets, "10-15", 60, null);
            default -> new PlanExercise(key, name(key), sets, "8-12", heavy ? 90 : 75, null);
        };
    }

    private String name(String key) {
        return catalog.find(key).orElseThrow().name();
    }

    private static String title(Input in) {
        return switch (in.goal()) {
            case "WEIGHT_LOSS" -> "Piano per dimagrire mantenendo i muscoli";
            case "MUSCLE_GAIN" -> "Piano per aumentare la massa muscolare";
            default -> "Piano per mantenerti in forma";
        };
    }

    private static String summary(Input in, int days) {
        String structure = days <= 3 ? "sessioni full body" : days == 4 ? "parte alta e parte bassa alternate"
            : "spinta, trazione e gambe";
        return days + (days == 1 ? " sessione" : " sessioni") + " a settimana con " + structure
            + ". Fai le sessioni nell'ordine indicato, nei giorni che preferisci, lasciando se puoi un giorno di riposo "
            + "tra due allenamenti sugli stessi muscoli.";
    }

    private static List<String> tips(Input in) {
        List<String> tips = new ArrayList<>();
        tips.add("Riscaldati 5-10 minuti prima di iniziare, con movimento leggero e qualche serie a carico basso.");
        tips.add("Quando completi tutte le serie al limite alto delle ripetizioni con buona tecnica, aumenta un po' il carico.");
        if ("BEGINNER".equals(in.level())) {
            tips.add("Le prime settimane servono a imparare i movimenti: meglio carichi leggeri e tecnica corretta.");
        }
        if ("WEIGHT_LOSS".equals(in.goal())) {
            tips.add("Il dimagrimento dipende soprattutto dall'alimentazione: segui il diario alimentare e le calorie obiettivo.");
        }
        if ("MUSCLE_GAIN".equals(in.goal())) {
            tips.add("Per crescere servono abbastanza calorie e proteine: controlla il diario alimentare.");
        }
        tips.add("Se senti dolore (non semplice fatica) fermati: in caso di dubbi chiedi a un medico o a un istruttore.");
        return tips;
    }
}
