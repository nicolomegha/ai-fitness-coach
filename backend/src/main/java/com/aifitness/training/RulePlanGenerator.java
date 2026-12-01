package com.aifitness.training;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.aifitness.training.PlanContent.PlanExercise;
import com.aifitness.training.PlanContent.Session;
import com.aifitness.training.TrainingPreferencesService.Activity;

/**
 * Piano settimanale a regole: gratuito, immediato, sempre disponibile (anche senza chiave Groq).
 * Ogni tipo di allenamento scelto ha i suoi modelli di sessione; durata, esperienza e obiettivo cambiano volume e
 * intensità; si usano solo esercizi possibili con l'attrezzatura indicata. Nella settimana i tipi si alternano,
 * evitando quando possibile due sessioni dello stesso tipo di fila.
 */
@Component
public class RulePlanGenerator {

    /**
     * @param activities tipi scelti con i giorni dedicati
     * @param equipment  attrezzatura disponibile (GYM comprende tutto tranne la piscina)
     * @param minutes    durata della sessione: 20, 30, 45, 60 o 90
     */
    public record Input(String goal, String level, List<Activity> activities, String otherActivity,
                        Set<String> equipment, int minutes) {

        /** Solo palestra, 60 minuti: il comportamento precedente alle preferenze. */
        public Input(int days, String goal, String level) {
            this(goal, level, List.of(new Activity("GYM", Math.max(1, Math.min(7, days)))), null, Set.of("GYM"), 60);
        }

        public int days() {
            return activities.stream().mapToInt(Activity::days).sum();
        }

        boolean beginner() {
            return "BEGINNER".equals(level);
        }

        boolean advanced() {
            return "ADVANCED".equals(level);
        }
    }

    private record Template(String name, String focus, List<String> exercises) {}

    // ---------------------------------------------------------------- palestra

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

    // ---------------------------------------------------------------- corpo libero

    /** Per ogni posizione, alternative in ordine di preferenza secondo l'attrezzatura. L'ultima posizione è il core. */
    private static final List<List<List<String>>> BODYWEIGHT_SESSIONS = List.of(
        List.of(List.of("push-up"), List.of("goblet-squat", "kettlebell-goblet-squat", "bodyweight-squat"),
            List.of("pull-up", "inverted-row", "band-row", "dumbbell-row", "superman"), List.of("lunge"),
            List.of("pike-push-up"), List.of("plank")),
        List.of(List.of("dips"), List.of("bulgarian-split-squat"),
            List.of("chin-up", "inverted-row", "band-row", "dumbbell-row", "superman"), List.of("glute-bridge"),
            List.of("step-up"), List.of("hollow-hold")),
        List.of(List.of("pike-push-up", "dumbbell-shoulder-press"), List.of("squat-jump", "bodyweight-squat"),
            List.of("inverted-row", "band-pull-apart", "rear-delt-fly", "superman"), List.of("step-up", "lunge"),
            List.of("push-up"), List.of("side-plank")));

    /** Esercizi a corpo libero difficili: poche ripetizioni, anche per chi vuole dimagrire. */
    private static final Set<String> HARD_BODYWEIGHT = Set.of("pull-up", "chin-up", "dips", "pike-push-up", "inverted-row");

    private static final Map<String, String> BODYWEIGHT_BEGINNER = Map.of(
        "pull-up", "inverted-row", "chin-up", "inverted-row", "dips", "push-up", "squat-jump", "bodyweight-squat",
        "pike-push-up", "push-up", "bulgarian-split-squat", "lunge", "hollow-hold", "dead-bug");

    private final ExerciseCatalog catalog;

    public RulePlanGenerator(ExerciseCatalog catalog) {
        this.catalog = catalog;
    }

    public PlanContent generate(Input in) {
        Map<String, Deque<Session>> byType = new LinkedHashMap<>();
        for (Activity a : in.activities()) {
            byType.put(a.type(), new ArrayDeque<>(sessionsFor(a.type(), a.days(), in)));
        }
        List<Session> ordered = interleave(byType);
        List<Session> sessions = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++) {
            Session s = ordered.get(i);
            sessions.add(new Session(i + 1, s.name(), s.focus(), s.exercises(), s.type(), in.minutes()));
        }
        return new PlanContent(title(in), summary(in), sessions, tips(in));
    }

    /** A ogni passo il tipo con più sessioni rimaste, diverso dal precedente se possibile. */
    static List<Session> interleave(Map<String, Deque<Session>> byType) {
        List<Session> out = new ArrayList<>();
        String previous = null;
        while (byType.values().stream().anyMatch(q -> !q.isEmpty())) {
            String pick = null;
            for (var e : byType.entrySet()) {
                if (e.getValue().isEmpty() || e.getKey().equals(previous)) continue;
                if (pick == null || e.getValue().size() > byType.get(pick).size()) pick = e.getKey();
            }
            if (pick == null) pick = previous; // resta solo il tipo appena usato
            out.add(byType.get(pick).poll());
            previous = pick;
        }
        return out;
    }

    private List<Session> sessionsFor(String type, int days, Input in) {
        if ("GYM".equals(type)) return gym(days, in);
        List<Session> list = new ArrayList<>();
        for (int i = 0; i < days; i++) {
            list.add(switch (type) {
                case "BODYWEIGHT" -> bodyweight(i, in);
                case "HIIT" -> hiit(i, in);
                case "RUNNING" -> running(i, days, in);
                case "CYCLING" -> cycling(i, days, in);
                case "SWIMMING" -> swimming(i, in);
                case "WALKING" -> walking(i, days, in);
                case "YOGA" -> yoga(i, in);
                case "PILATES" -> pilates(i, in);
                case "MOBILITY" -> mobility(i, in);
                default -> other(in);
            });
        }
        return list;
    }

    // ---------------------------------------------------------------- palestra

    private List<Session> gym(int days, Input in) {
        List<Template> week = switch (Math.max(1, Math.min(7, days))) {
            case 1 -> List.of(FULL_A);
            case 2 -> List.of(FULL_A, FULL_B);
            case 3 -> List.of(FULL_A, FULL_B, FULL_C);
            case 4 -> List.of(UPPER_A, LOWER_A, UPPER_B, LOWER_B);
            case 5 -> List.of(UPPER_A, LOWER_A, PUSH, PULL, LEGS);
            case 6 -> List.of(PUSH, PULL, LEGS, UPPER_B, LOWER_B, FULL_C);
            default -> List.of(PUSH, PULL, LEGS, UPPER_B, LOWER_B, FULL_C, RECOVERY);
        };
        int count = strengthCount(in);
        List<Session> sessions = new ArrayList<>();
        for (Template t : week) {
            List<String> keys = new ArrayList<>(t == RECOVERY ? t.exercises() : t.exercises().subList(0, Math.min(count, 6) - 1));
            if (t != RECOVERY) keys.add(t.exercises().get(t.exercises().size() - 1)); // il core resta sempre
            List<PlanExercise> exercises = new ArrayList<>();
            for (String key : keys) {
                String k = in.beginner() ? BEGINNER_SWAP.getOrDefault(key, key) : key;
                if (exercises.stream().anyMatch(e -> k.equals(e.exerciseKey()))) continue; // niente doppioni
                exercises.add(strengthExercise(k, in, t == RECOVERY));
            }
            if (t != RECOVERY && count > 6) {
                exercises.add(new PlanExercise("rowing-machine", name("rowing-machine"), 1, "10 min", 0,
                    "Ritmo costante per chiudere la sessione."));
            }
            if ("WEIGHT_LOSS".equals(in.goal()) && t != RECOVERY && in.minutes() >= 45) {
                exercises.add(new PlanExercise("cycling", name("cycling"), 1, in.minutes() >= 60 ? "15-20 min" : "10 min", 0,
                    "Ritmo moderato: riesci a parlare ma non a cantare."));
            }
            sessions.add(new Session(0, t.name(), t.focus(), exercises, "GYM", in.minutes()));
        }
        return sessions;
    }

    /** Esercizi di forza per sessione: dipende dalla durata, con un tetto per esperienza. */
    static int strengthCount(Input in) {
        int byMinutes = switch (in.minutes()) {
            case 20 -> 3;
            case 30 -> 4;
            case 45 -> 5;
            case 90 -> 7;
            default -> 6;
        };
        int byLevel = in.beginner() ? 4 : in.advanced() ? 6 : 5;
        if (in.minutes() >= 90) byLevel++;
        return Math.max(3, Math.min(byMinutes, byLevel));
    }

    private PlanExercise strengthExercise(String key, Input in, boolean recovery) {
        String type = catalog.find(key).orElseThrow().type();
        if (recovery) {
            return "walking".equals(key)
                ? new PlanExercise(key, name(key), 1, "30-40 min", 0, "Passo svelto, all'aperto se puoi.")
                : new PlanExercise(key, name(key), 2, "30 s", 30, null);
        }
        if ("CARDIO".equals(type)) { // plank e simili: a tempo
            return new PlanExercise(key, name(key), 3, in.beginner() ? "20-30 s" : "30-45 s", 45, null);
        }
        int sets = in.advanced() ? 4 : in.minutes() <= 30 ? 2 : 3;
        boolean heavy = COMPOUND.contains(key) && !in.beginner();
        return switch (in.goal()) {
            case "MUSCLE_GAIN" -> heavy
                ? new PlanExercise(key, name(key), sets, "6-8", 120, "Carico impegnativo, tecnica pulita.")
                : new PlanExercise(key, name(key), sets, "8-12", 90, null);
            case "WEIGHT_LOSS" -> new PlanExercise(key, name(key), sets, "10-15", 60, null);
            default -> new PlanExercise(key, name(key), sets, "8-12", heavy ? 90 : 75, null);
        };
    }

    // ---------------------------------------------------------------- corpo libero

    private Session bodyweight(int index, Input in) {
        List<List<String>> slots = BODYWEIGHT_SESSIONS.get(index % BODYWEIGHT_SESSIONS.size());
        int count = strengthCount(in);
        int sets = in.advanced() ? 4 : in.minutes() <= 30 ? 2 : 3;
        String timedReps = in.beginner() ? "20-30 s" : "30-45 s";
        List<PlanExercise> exercises = new ArrayList<>();
        for (int i = 0; i < slots.size() - 1 && exercises.size() < count - 1; i++) {
            String key = firstPossible(slots.get(i), in.equipment());
            if (key == null) continue;
            String k = in.beginner() ? BODYWEIGHT_BEGINNER.getOrDefault(key, key) : key;
            if (exercises.stream().anyMatch(e -> k.equals(e.exerciseKey()))) continue;
            boolean timed = "CARDIO".equals(catalog.find(k).orElseThrow().type());
            exercises.add(timed
                ? new PlanExercise(k, name(k), sets, timedReps, 45, null)
                : new PlanExercise(k, name(k), sets,
                    HARD_BODYWEIGHT.contains(k) ? (in.beginner() ? "4-8" : "5-10")
                        : in.beginner() ? "6-10" : "WEIGHT_LOSS".equals(in.goal()) ? "12-20" : "8-15",
                    "MUSCLE_GAIN".equals(in.goal()) ? 90 : 60,
                    in.beginner() ? null : "Fermati 1-2 ripetizioni prima del cedimento."));
        }
        // Il core (ultima posizione) resta anche nelle sessioni brevi.
        String core = firstPossible(slots.get(slots.size() - 1), in.equipment());
        String coreKey = in.beginner() ? BODYWEIGHT_BEGINNER.getOrDefault(core, core) : core;
        exercises.add(new PlanExercise(coreKey, name(coreKey), 3, timedReps, 45, null));
        String letter = String.valueOf((char) ('A' + index % BODYWEIGHT_SESSIONS.size()));
        return new Session(0, "Corpo libero " + letter, "Tutto il corpo, a casa o all'aperto", exercises, "BODYWEIGHT", in.minutes());
    }

    // ---------------------------------------------------------------- circuiti / HIIT

    private Session hiit(int index, Input in) {
        List<String> pool = new ArrayList<>(index % 2 == 0
            ? List.of("jumping-jack", "squat-jump", "push-up", "mountain-climber", "skater-jump", "burpee", "high-knees")
            : List.of("high-knees", "lunge", "bear-crawl", "push-up", "squat-jump", "plank", "jumping-jack"));
        if (in.equipment().contains("KETTLEBELL") || in.equipment().contains("GYM")) pool.add(1, "kettlebell-swing");
        if (in.beginner()) {
            pool.replaceAll(k -> switch (k) {
                case "burpee", "squat-jump" -> "bodyweight-squat";
                case "skater-jump" -> "lunge";
                default -> k;
            });
        }
        List<String> circuit = pool.stream().distinct().limit(in.minutes() <= 20 ? 4 : in.minutes() <= 30 ? 5 : 6).toList();
        int work = in.beginner() ? 30 : in.advanced() ? 45 : 40;
        int rest = in.beginner() ? 30 : in.advanced() ? 15 : 20;
        // Giri: il tempo centrale (10 minuti vanno a riscaldamento e defaticamento) diviso un giro più 1 minuto di pausa.
        double roundMinutes = circuit.size() * (work + rest) / 60.0 + 1;
        int rounds = (int) Math.max(2, Math.min(6, Math.floor((in.minutes() - 10) / roundMinutes)));
        List<PlanExercise> exercises = new ArrayList<>();
        exercises.add(warmUp(5));
        for (String k : circuit) {
            exercises.add(new PlanExercise(k, name(k), rounds, work + " s", rest,
                "In circuito: un esercizio dopo l'altro, 1 minuto di pausa tra i giri."));
        }
        exercises.add(coolDown(5));
        return new Session(0, index % 2 == 0 ? "Circuito HIIT A" : "Circuito HIIT B",
            rounds + " giri da " + circuit.size() + " esercizi", exercises, "HIIT", in.minutes());
    }

    // ---------------------------------------------------------------- corsa, bici, nuoto, camminata

    private Session running(int index, int days, Input in) {
        int main = Math.max(10, in.minutes() - 10);
        int kind = days >= 3 ? index % 3 : index % 2; // 0 facile, 1 ripetute, 2 lungo
        if (in.beginner() && kind != 0) kind = 3;     // chi inizia: corsa-camminata
        PlanExercise core;
        String name;
        String focus;
        switch (kind) {
            case 1 -> {
                core = new PlanExercise("interval-run", name("interval-run"), Math.max(4, Math.min(10, main / 3)), "1 min veloce", 90,
                    "Ritmo sostenuto ma controllato; recupero camminando o corricchiando.");
                name = "Corsa: ripetute";
                focus = "Velocità e capacità aerobica";
            }
            case 2 -> {
                core = new PlanExercise("running", name("running"), 1, Math.round(main * 1.2) + " min", 0,
                    "Ritmo facile e costante: il lungo della settimana.");
                name = "Corsa: lungo lento";
                focus = "Resistenza";
            }
            case 3 -> {
                core = new PlanExercise("run-walk", name("run-walk"), 1, main + " min", 0,
                    "Alterna 1 minuto di corsa leggera e 2 di camminata; ogni settimana aumenta un po' la corsa.");
                name = "Corsa-camminata";
                focus = "Costruire la base";
            }
            default -> {
                core = new PlanExercise("running", name("running"), 1, main + " min", 0, "Ritmo facile: riesci a parlare mentre corri.");
                name = "Corsa facile";
                focus = "Base aerobica";
            }
        }
        return new Session(0, name, focus, List.of(warmUp(5), core, coolDown(5)), "RUNNING", in.minutes());
    }

    private Session cycling(int index, int days, Input in) {
        int main = Math.max(10, in.minutes() - 10);
        boolean intervals = !in.beginner() && index % 2 == 1;
        PlanExercise core = intervals
            ? new PlanExercise("bike-intervals", name("bike-intervals"), Math.max(3, Math.min(8, main / 5)), "3 min forte", 120,
                "Intensità alta ma sostenibile per tutti i 3 minuti; recupero pedalando piano.")
            : new PlanExercise("cycling", name("cycling"), 1, main + " min", 0,
                days >= 3 && index % 3 == 2 ? "Uscita più lunga a ritmo facile." : "Ritmo moderato e costante.");
        List<PlanExercise> ex = List.of(
            new PlanExercise("cycling", name("cycling"), 1, "5 min", 0, "Riscaldamento a ritmo leggero."), core, coolDown(5));
        return new Session(0, intervals ? "Bici: ripetute" : "Bici: fondo",
            intervals ? "Potenza e capacità aerobica" : "Resistenza", ex, "CYCLING", in.minutes());
    }

    private Session swimming(int index, Input in) {
        int main = Math.max(10, in.minutes() - 15);
        boolean intervals = index % 2 == 1 && !in.beginner();
        PlanExercise core = intervals
            ? new PlanExercise("swim-intervals", name("swim-intervals"), Math.max(4, Math.min(12, main / 3)), "50 m", 30,
                "Ritmo sostenuto; 30 secondi di pausa a bordo vasca.")
            : new PlanExercise("swimming", name("swimming"), 1, main + " min", 0,
                in.beginner() ? "Nuota a tratti e fermati quando serve: l'obiettivo è stare in acqua senza fretta."
                    : "Nuoto continuo a ritmo moderato.");
        List<PlanExercise> ex = List.of(
            new PlanExercise("swimming", name("swimming"), 1, "5 min", 0, "Riscaldamento in acqua, stile a scelta e lento."),
            new PlanExercise("swim-drills", name("swim-drills"), 1, "5-10 min", 0,
                "Gambe con tavoletta, respirazione, scivolamento: la tecnica conta più della velocità."),
            core, coolDown(5));
        return new Session(0, intervals ? "Nuoto: ripetute" : "Nuoto: tecnica e fondo", "Resistenza e tecnica", ex,
            "SWIMMING", in.minutes());
    }

    private Session walking(int index, int days, Input in) {
        boolean hike = days >= 2 && index == days - 1 && in.minutes() >= 60;
        String key = hike ? "hiking" : "brisk-walk";
        List<PlanExercise> ex = List.of(new PlanExercise(key, name(key), 1, in.minutes() + " min", 0,
            hike ? "Percorso con salite, scarpe adatte e acqua con te."
                : "Passo svelto: respiro più veloce ma riesci a parlare. Inserisci qualche salita o scala se puoi."));
        return new Session(0, hike ? "Trekking" : "Camminata veloce", "Movimento aerobico a basso impatto", ex, "WALKING", in.minutes());
    }

    // ---------------------------------------------------------------- yoga, pilates, mobilità

    private Session yoga(int index, Input in) {
        List<PlanExercise> all = List.of(
            new PlanExercise("sun-salutation", name("sun-salutation"), 1, in.beginner() ? "3 giri" : "5 giri", 0, "Movimento legato al respiro."),
            new PlanExercise("warrior-flow", name("warrior-flow"), 2, "5 respiri per posizione", 0, "Guerriero I, II e triangolo, per lato."),
            new PlanExercise("downward-dog", name("downward-dog"), 3, "5 respiri", 0, null),
            new PlanExercise("tree-pose", name("tree-pose"), 2, "30-45 s per lato", 0, "Equilibrio: appoggiati al muro se serve."),
            new PlanExercise("pigeon-pose", name("pigeon-pose"), 1, "1-2 min per lato", 0, null),
            new PlanExercise("child-pose", name("child-pose"), 1, "1 min", 0, null),
            new PlanExercise("yoga-relaxation", name("yoga-relaxation"), 1, "5 min", 0, "Sdraiato, respiro lento."));
        return new Session(0, index % 2 == 0 ? "Yoga: flusso" : "Yoga: equilibrio e allungamento", "Mobilità, forza e respiro",
            pickByDuration(all, in.minutes()), "YOGA", in.minutes());
    }

    private Session pilates(int index, Input in) {
        String reps = in.beginner() ? "6-8" : "8-10";
        List<PlanExercise> all = List.of(
            new PlanExercise("pilates-hundred", name("pilates-hundred"), 1, in.beginner() ? "50 battute" : "100 battute", 0,
                "Ginocchia piegate se la schiena si inarca."),
            new PlanExercise("pilates-roll-up", name("pilates-roll-up"), 2, reps, 30, null),
            new PlanExercise("single-leg-stretch", name("single-leg-stretch"), 2, reps + " per lato", 30, null),
            new PlanExercise("glute-bridge", name("glute-bridge"), 2, "10-12", 30, null),
            new PlanExercise("side-kick", name("side-kick"), 2, reps + " per lato", 30, null),
            new PlanExercise("pilates-swimming", name("pilates-swimming"), 2, "30 s", 30, null),
            new PlanExercise("spine-stretch", name("spine-stretch"), 1, "6-8", 0, null));
        return new Session(0, index % 2 == 0 ? "Pilates A" : "Pilates B", "Core, postura e controllo",
            pickByDuration(all, in.minutes()), "PILATES", in.minutes());
    }

    private Session mobility(int index, Input in) {
        List<PlanExercise> all = List.of(
            new PlanExercise("cat-cow", name("cat-cow"), 1, "10 ripetizioni", 0, null),
            new PlanExercise("hip-90-90", name("hip-90-90"), 2, "8 per lato", 0, null),
            new PlanExercise("thoracic-rotation", name("thoracic-rotation"), 2, "8 per lato", 0, null),
            new PlanExercise("shoulder-mobility", name("shoulder-mobility"), 2, "10", 0, null),
            new PlanExercise("hamstring-stretch", name("hamstring-stretch"), 2, "45 s per lato", 0, "Allungamento dolce, senza dolore."),
            new PlanExercise("hip-flexor-stretch", name("hip-flexor-stretch"), 2, "45 s per lato", 0, null),
            new PlanExercise("child-pose", name("child-pose"), 1, "1 min", 0, null));
        return new Session(0, index % 2 == 0 ? "Mobilità: anche e schiena" : "Mobilità: tutto il corpo", "Articolazioni e flessibilità",
            pickByDuration(all, in.minutes()), "MOBILITY", in.minutes());
    }

    /** 20 minuti: 4 esercizi, 30: 5, 45: 6, oltre tutti. Si chiude sempre con l'ultimo (rilassamento o allungamento). */
    static List<PlanExercise> pickByDuration(List<PlanExercise> all, int minutes) {
        int n = minutes <= 20 ? 4 : minutes <= 30 ? 5 : minutes <= 45 ? 6 : all.size();
        if (n >= all.size()) return all;
        List<PlanExercise> out = new ArrayList<>(all.subList(0, n - 1));
        out.add(all.get(all.size() - 1));
        return out;
    }

    // ---------------------------------------------------------------- altro

    private Session other(Input in) {
        String activity = in.otherActivity() == null || in.otherActivity().isBlank() ? "Attività a scelta" : capitalize(in.otherActivity());
        int main = Math.max(10, in.minutes() - 15);
        List<PlanExercise> ex = List.of(
            warmUp(10),
            new PlanExercise(null, activity, 1, main + " min", 0, "Parte principale: intensità adatta al tuo livello."),
            coolDown(5));
        return new Session(0, activity, "Attività scelta da te", ex, "OTHER", in.minutes());
    }

    // ---------------------------------------------------------------- comuni

    private PlanExercise warmUp(int minutes) {
        return new PlanExercise("warm-up", name("warm-up"), 1, minutes + " min", 0, "Movimento leggero e mobilità delle articolazioni.");
    }

    private PlanExercise coolDown(int minutes) {
        return new PlanExercise("cool-down", name("cool-down"), 1, minutes + " min", 0, null);
    }

    private String firstPossible(List<String> keys, Set<String> equipment) {
        return keys.stream().filter(k -> catalog.find(k).orElseThrow().possibleWith(equipment)).findFirst()
            .orElse(keys.get(keys.size() - 1));
    }

    private String name(String key) {
        return catalog.find(key).orElseThrow().name();
    }

    private static String capitalize(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String label(Activity a, Input in) {
        if ("OTHER".equals(a.type()) && in.otherActivity() != null) return in.otherActivity().toLowerCase(Locale.ITALIAN);
        return TrainingActivity.of(a.type()).map(TrainingActivity::label).orElse(a.type()).toLowerCase(Locale.ITALIAN);
    }

    private static boolean onlyGym(Input in) {
        return in.activities().size() == 1 && "GYM".equals(in.activities().get(0).type());
    }

    private static String title(Input in) {
        if (onlyGym(in)) {
            return switch (in.goal()) {
                case "WEIGHT_LOSS" -> "Piano per dimagrire mantenendo i muscoli";
                case "MUSCLE_GAIN" -> "Piano per aumentare la massa muscolare";
                default -> "Piano per mantenerti in forma";
            };
        }
        String goal = switch (in.goal()) {
            case "WEIGHT_LOSS" -> "Dimagrire";
            case "MUSCLE_GAIN" -> "Massa muscolare";
            default -> "In forma";
        };
        String title = goal + " con " + joinItalian(in.activities().stream().map(a -> label(a, in)).toList());
        return title.length() > 80 ? title.substring(0, 80) : title;
    }

    /** "a", "a e b", "a, b e c". */
    static String joinItalian(List<String> items) {
        if (items.size() <= 1) return String.join("", items);
        return String.join(", ", items.subList(0, items.size() - 1)) + " e " + items.get(items.size() - 1);
    }

    private static String summary(Input in) {
        int days = in.days();
        String split = in.activities().size() == 1
            ? label(in.activities().get(0), in)
            : in.activities().stream().map(a -> a.days() + " " + label(a, in)).collect(Collectors.joining(", "));
        String gymNote = "";
        if (onlyGym(in)) {
            int d = in.activities().get(0).days();
            gymNote = " con " + (d <= 3 ? "sessioni full body" : d == 4 ? "parte alta e parte bassa alternate" : "spinta, trazione e gambe");
        }
        return days + (days == 1 ? " sessione" : " sessioni") + " a settimana (" + split + ")" + gymNote
            + ", circa " + in.minutes() + " minuti l'una. Fai le sessioni nell'ordine indicato, nei giorni che preferisci, "
            + "lasciando se puoi un giorno di riposo tra due sessioni impegnative.";
    }

    private static List<String> tips(Input in) {
        Set<String> types = in.activities().stream().map(Activity::type).collect(Collectors.toSet());
        List<String> tips = new ArrayList<>();
        tips.add("Riscaldati 5-10 minuti prima di iniziare, con movimento leggero.");
        if (types.contains("GYM") || types.contains("BODYWEIGHT")) {
            tips.add("Quando completi tutte le serie al limite alto delle ripetizioni con buona tecnica, aumenta un po' il carico o la difficoltà.");
        }
        if (types.contains("RUNNING") || types.contains("CYCLING") || types.contains("SWIMMING") || types.contains("WALKING")) {
            tips.add("Aumenta durata o distanza al massimo del 10% a settimana: il corpo ha bisogno di tempo per adattarsi.");
        }
        if (types.contains("YOGA") || types.contains("PILATES") || types.contains("MOBILITY")) {
            tips.add("Negli esercizi di allungamento cerca una tensione piacevole, mai dolore; respira lentamente.");
        }
        if (in.beginner()) tips.add("Le prime settimane servono a imparare i movimenti: meglio andare piano e con la tecnica corretta.");
        if ("WEIGHT_LOSS".equals(in.goal())) {
            tips.add("Il dimagrimento dipende soprattutto dall'alimentazione: segui il diario alimentare e le calorie obiettivo.");
        }
        if ("MUSCLE_GAIN".equals(in.goal())) tips.add("Per crescere servono abbastanza calorie e proteine: controlla il diario alimentare.");
        // Al massimo 5 consigli; quello sulla sicurezza resta sempre.
        List<String> out = new ArrayList<>(tips.subList(0, Math.min(tips.size(), 4)));
        out.add("Se senti dolore (non semplice fatica) fermati: in caso di dubbi chiedi a un medico o a un istruttore.");
        return out;
    }
}
