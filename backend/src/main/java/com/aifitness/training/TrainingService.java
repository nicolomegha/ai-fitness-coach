package com.aifitness.training;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.fitness.FitnessProfile;
import com.aifitness.fitness.FitnessProfileRepository;
import com.aifitness.training.TrainingDtos.ExerciseBlock;
import com.aifitness.training.TrainingDtos.ProgressPoint;
import com.aifitness.training.TrainingDtos.ProgressResponse;
import com.aifitness.training.TrainingDtos.SetRequest;
import com.aifitness.training.TrainingDtos.SetResponse;
import com.aifitness.training.TrainingDtos.SummaryResponse;
import com.aifitness.training.TrainingDtos.UsedExercise;
import com.aifitness.training.TrainingDtos.WeekSummary;
import com.aifitness.training.TrainingDtos.WorkoutRequest;
import com.aifitness.training.TrainingDtos.WorkoutResponse;

@Service
public class TrainingService {

    static final ZoneId ZONE = ZoneId.of("Europe/Rome");
    /** Storico considerato per esercizi usati e progressi. */
    static final int HISTORY_DAYS = 365;
    /** Oltre queste ripetizioni la formula di Epley stima male il massimale. */
    static final int MAX_REPS_FOR_1RM = 12;

    private final WorkoutRepository workouts;
    private final TrainingPlanRepository plans;
    private final FitnessProfileRepository profiles;
    private final ExerciseCatalog catalog;
    private final Clock clock;

    public TrainingService(WorkoutRepository workouts, TrainingPlanRepository plans, FitnessProfileRepository profiles,
                           ExerciseCatalog catalog, Clock clock) {
        this.workouts = workouts;
        this.plans = plans;
        this.profiles = profiles;
        this.catalog = catalog;
        this.clock = clock;
    }

    public LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    public static LocalDate weekStart(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    // ------------------------------------------------------------------------------ allenamenti

    @Transactional
    public WorkoutResponse create(UUID userId, WorkoutRequest r) {
        if (r.performedOn().isAfter(today().plusDays(1))) throw new FutureDateException();
        if (r.planDay() != null && r.planId() == null) throw new InvalidPlanException();
        if (r.planId() != null && plans.findByIdAndUserId(r.planId(), userId).isEmpty()) throw new InvalidPlanException();

        Workout w = new Workout(userId, r.performedOn(), r.title().trim(), r.durationMin(), r.perceivedEffort(),
            blankToNull(r.notes()), r.planId(), r.planDay());
        for (SetRequest s : r.sets()) {
            String key = blankToNull(s.exerciseKey());
            String name = s.exerciseName().trim();
            if (key != null) {
                name = catalog.find(key).orElseThrow(() -> new UnknownExerciseException(s.exerciseKey())).name();
            } else {
                // Un nome scritto a mano uguale a un esercizio del catalogo viene collegato al catalogo.
                var known = catalog.findByName(name);
                if (known.isPresent()) {
                    key = known.get().key();
                    name = known.get().name();
                }
            }
            w.addSet(new WorkoutSet(key, name, s.reps(), s.weightKg(), s.durationSec(), s.distanceKm()));
        }
        return toResponse(workouts.save(w));
    }

    @Transactional(readOnly = true)
    public List<WorkoutResponse> list(UUID userId, LocalDate from, LocalDate to) {
        return workouts.findWithSets(userId, from, to).stream().map(TrainingService::toResponse).toList();
    }

    @Transactional
    public boolean delete(UUID userId, UUID workoutId) {
        return workouts.findByIdAndUserId(workoutId, userId).map(w -> {
            workouts.delete(w);
            return true;
        }).orElse(false);
    }

    public static WorkoutResponse toResponse(Workout w) {
        List<ExerciseBlock> blocks = new ArrayList<>();
        String currentId = null;
        List<SetResponse> current = null;
        for (WorkoutSet s : w.getSets()) {
            if (!s.exerciseId().equals(currentId)) {
                currentId = s.exerciseId();
                current = new ArrayList<>();
                blocks.add(new ExerciseBlock(s.getExerciseKey(), s.getExerciseName(), current));
            }
            current.add(new SetResponse(s.getReps(), s.getWeightKg(), s.getDurationSec(), s.getDistanceKm()));
        }
        return new WorkoutResponse(w.getId(), w.getPerformedOn(), w.getTitle(), w.getDurationMin(), w.getPerceivedEffort(),
            w.getNotes(), w.getPlanId(), w.getPlanDay(), w.getCreatedAt(), blocks, w.getSets().size(), volume(w.getSets()));
    }

    // ---------------------------------------------------------------------------------- riepilogo

    @Transactional(readOnly = true)
    public SummaryResponse summary(UUID userId, int weeks) {
        LocalDate thisWeek = weekStart(today());
        LocalDate first = thisWeek.minusWeeks(weeks - 1L);
        Map<LocalDate, List<Workout>> byWeek = new TreeMap<>();
        for (int i = 0; i < weeks; i++) byWeek.put(first.plusWeeks(i), new ArrayList<>());
        for (Workout w : workouts.findWithSets(userId, first, thisWeek.plusDays(6))) {
            byWeek.get(weekStart(w.getPerformedOn())).add(w);
        }
        List<WeekSummary> result = byWeek.entrySet().stream()
            .map(e -> new WeekSummary(e.getKey(), e.getValue().size(),
                e.getValue().stream().map(Workout::getDurationMin).filter(Objects::nonNull).mapToInt(Integer::intValue).sum(),
                e.getValue().stream().map(w -> volume(w.getSets())).reduce(BigDecimal.ZERO, BigDecimal::add)))
            .toList();
        return new SummaryResponse(result, targetPerWeek(userId));
    }

    Integer targetPerWeek(UUID userId) {
        return profiles.findByUser_Id(userId).map(FitnessProfile::getTrainingDaysPerWeek).orElse(null);
    }

    // --------------------------------------------------------------------------------- progressi

    @Transactional(readOnly = true)
    public List<UsedExercise> usedExercises(UUID userId) {
        record Acc(WorkoutSet latest, LocalDate lastDate, Set<UUID> workouts) {}
        Map<String, Acc> acc = new LinkedHashMap<>();
        // Dal più recente: il primo incontro di ogni esercizio fornisce nome e data dell'ultima volta.
        for (Workout w : recentWorkouts(userId)) {
            for (WorkoutSet s : w.getSets()) {
                acc.computeIfAbsent(s.exerciseId(), id -> new Acc(s, w.getPerformedOn(), new HashSet<>())).workouts().add(w.getId());
            }
        }
        return acc.entrySet().stream()
            .map(e -> new UsedExercise(e.getKey(), e.getValue().latest().getExerciseKey(), e.getValue().latest().getExerciseName(),
                typeOf(e.getValue().latest()), e.getValue().lastDate(), e.getValue().workouts().size()))
            .sorted(Comparator.comparing(UsedExercise::lastDate).reversed().thenComparing(UsedExercise::exerciseName))
            .toList();
    }

    @Transactional(readOnly = true)
    public ProgressResponse progress(UUID userId, String exerciseId) {
        Map<LocalDate, List<WorkoutSet>> byDate = new TreeMap<>();
        for (Workout w : recentWorkouts(userId)) {
            for (WorkoutSet s : w.getSets()) {
                if (s.exerciseId().equals(exerciseId)) byDate.computeIfAbsent(w.getPerformedOn(), d -> new ArrayList<>()).add(s);
            }
        }
        if (byDate.isEmpty()) throw new UnknownExerciseException(exerciseId);

        WorkoutSet sample = byDate.values().iterator().next().get(0);
        List<ProgressPoint> points = byDate.entrySet().stream().map(e -> point(e.getKey(), e.getValue())).toList();
        String name = byDate.get(((TreeMap<LocalDate, List<WorkoutSet>>) byDate).lastKey()).get(0).getExerciseName();
        return new ProgressResponse(exerciseId, name, typeOf(sample), points);
    }

    static ProgressPoint point(LocalDate date, List<WorkoutSet> sets) {
        WorkoutSet best = null;
        BigDecimal best1rm = null;
        int totalReps = 0;
        int duration = 0;
        BigDecimal distance = BigDecimal.ZERO;
        boolean hasDuration = false, hasDistance = false;
        for (WorkoutSet s : sets) {
            if (s.getReps() != null) totalReps += s.getReps();
            if (s.getDurationSec() != null) { duration += s.getDurationSec(); hasDuration = true; }
            if (s.getDistanceKm() != null) { distance = distance.add(s.getDistanceKm()); hasDistance = true; }
            if (s.getWeightKg() != null && s.getReps() != null) {
                if (best == null || s.getWeightKg().compareTo(best.getWeightKg()) > 0
                        || (s.getWeightKg().compareTo(best.getWeightKg()) == 0 && s.getReps() > best.getReps())) {
                    best = s;
                }
                if (s.getReps() <= MAX_REPS_FOR_1RM) {
                    BigDecimal e1rm = epley(s.getWeightKg(), s.getReps());
                    if (best1rm == null || e1rm.compareTo(best1rm) > 0) best1rm = e1rm;
                }
            }
        }
        return new ProgressPoint(date,
            best == null ? null : best.getWeightKg(),
            best == null ? maxReps(sets) : best.getReps(),
            best1rm, volume(sets), totalReps,
            hasDuration ? duration : null,
            hasDistance ? distance.setScale(2, RoundingMode.HALF_UP) : null);
    }

    /** Massimale stimato: peso × (1 + ripetizioni / 30). Con una ripetizione è il peso stesso. */
    public static BigDecimal epley(BigDecimal weight, int reps) {
        if (reps <= 1) return weight.setScale(1, RoundingMode.HALF_UP);
        return weight.multiply(BigDecimal.valueOf(1 + reps / 30.0)).setScale(1, RoundingMode.HALF_UP);
    }

    private static Integer maxReps(List<WorkoutSet> sets) {
        return sets.stream().map(WorkoutSet::getReps).filter(Objects::nonNull).max(Integer::compare).orElse(null);
    }

    static BigDecimal volume(List<WorkoutSet> sets) {
        BigDecimal v = BigDecimal.ZERO;
        for (WorkoutSet s : sets) {
            if (s.getReps() != null && s.getWeightKg() != null) v = v.add(s.getWeightKg().multiply(BigDecimal.valueOf(s.getReps())));
        }
        return v.setScale(1, RoundingMode.HALF_UP);
    }

    private String typeOf(WorkoutSet s) {
        return catalog.find(s.getExerciseKey()).map(ExerciseCatalog.Exercise::type)
            .orElse(s.getReps() != null ? (s.getWeightKg() != null ? "STRENGTH" : "BODYWEIGHT") : "CARDIO");
    }

    private List<Workout> recentWorkouts(UUID userId) {
        LocalDate today = today();
        return workouts.findWithSets(userId, today.minusDays(HISTORY_DAYS), today.plusDays(1));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    public static class FutureDateException extends RuntimeException {
        public FutureDateException() {
            super("performedOn cannot be in the future");
        }
    }

    public static class InvalidPlanException extends RuntimeException {
        public InvalidPlanException() {
            super("Unknown plan");
        }
    }

    public static class UnknownExerciseException extends RuntimeException {
        public UnknownExerciseException(String id) {
            super("Unknown exercise: " + id);
        }
    }
}
