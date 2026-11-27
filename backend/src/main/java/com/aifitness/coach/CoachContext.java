package com.aifitness.coach;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.nutrition.FoodEntry;
import com.aifitness.nutrition.FoodEntryRepository;
import com.aifitness.targets.TargetCalculator;
import com.aifitness.targets.TargetsService;
import com.aifitness.training.PlanService;
import com.aifitness.training.TrainingDtos.PlanState;
import com.aifitness.training.TrainingService;
import com.aifitness.training.Workout;
import com.aifitness.training.WorkoutRepository;
import com.aifitness.training.WorkoutSet;

/**
 * Riassume per il coach diario alimentare e allenamenti, accanto a profilo e misure.
 * Solo numeri e nomi di esercizi del catalogo o scelti dall'utente: nessun dato identificativo.
 */
@Component
public class CoachContext implements CoachEnricher {

    /** Giorni di diario considerati (escluso oggi, ancora in corso). */
    static final int NUTRITION_DAYS = 7;
    /** Sotto questa soglia il giorno è considerato registrato solo in parte. */
    static final double MIN_DAY_KCAL = 800;
    /** Settimane complete (esclusa quella in corso) per la media degli allenamenti. */
    static final int TRAINING_WEEKS = 4;
    /** Periodo per i progressi sui carichi. */
    static final int LIFT_DAYS = 42;
    static final int MAX_LIFTS = 3;

    private final FoodEntryRepository food;
    private final WorkoutRepository workouts;
    private final TargetsService targets;
    private final PlanService plans;

    public CoachContext(FoodEntryRepository food, WorkoutRepository workouts, TargetsService targets, PlanService plans) {
        this.food = food;
        this.workouts = workouts;
        this.targets = targets;
        this.plans = plans;
    }

    @Override
    @Transactional(readOnly = true)
    public CoachInput enrich(CoachInput base, UUID userId) {
        LocalDate today = base.today();
        TargetCalculator.Targets t = targets.findTargets(userId).orElse(null);
        return base.with(nutrition(userId, today, t), training(userId, today));
    }

    CoachInput.Nutrition nutrition(UUID userId, LocalDate today, TargetCalculator.Targets t) {
        Map<LocalDate, double[]> byDay = new TreeMap<>();
        for (FoodEntry e : food.findByUserIdAndEatenOnBetweenOrderByEatenOnAsc(userId, today.minusDays(NUTRITION_DAYS),
                today.minusDays(1))) {
            double[] d = byDay.computeIfAbsent(e.getEatenOn(), k -> new double[4]);
            d[0] += e.getKcal().doubleValue();
            d[1] += e.getProteinG().doubleValue();
            d[2] += e.getCarbsG().doubleValue();
            d[3] += e.getFatG().doubleValue();
        }
        List<double[]> days = byDay.values().stream().filter(d -> d[0] >= MIN_DAY_KCAL).toList();
        double[] avg = new double[4];
        for (double[] d : days) for (int i = 0; i < 4; i++) avg[i] += d[i] / days.size();

        return new CoachInput.Nutrition(NUTRITION_DAYS, days.size(), round(avg[0]), round(avg[1]), round(avg[2]),
            round(avg[3]),
            t == null ? null : t.calories(),
            t == null ? null : t.proteinG(),
            t == null ? null : t.tdeeKcal(),
            t == null ? null : t.tdeeSource());
    }

    CoachInput.Training training(UUID userId, LocalDate today) {
        LocalDate thisWeek = TrainingService.weekStart(today);
        LocalDate from = thisWeek.minusWeeks(TRAINING_WEEKS);
        LocalDate liftsFrom = today.minusDays(LIFT_DAYS);
        List<Workout> recent = workouts.findWithSets(userId, from.isBefore(liftsFrom) ? from : liftsFrom, today);

        long previousWeeks = recent.stream()
            .filter(w -> !w.getPerformedOn().isBefore(from) && w.getPerformedOn().isBefore(thisWeek)).count();
        PlanState state = plans.state(userId);
        int planSessions = state.plan() == null ? 0 : state.plan().content().sessions().size();
        LocalDate last = recent.stream().map(Workout::getPerformedOn).max(Comparator.naturalOrder()).orElse(null);

        return new CoachInput.Training(TRAINING_WEEKS, round((double) previousWeeks / TRAINING_WEEKS),
            state.sessionsThisWeek(), state.targetPerWeek(), planSessions, state.completedPlanDays().size(),
            lifts(recent.stream().filter(w -> !w.getPerformedOn().isBefore(liftsFrom)).toList()), last);
    }

    /** Esercizi con carico: massimale stimato della prima e dell'ultima sessione del periodo. */
    static List<CoachInput.Lift> lifts(List<Workout> workouts) {
        record Session(LocalDate date, double oneRm, String name) {}
        Map<String, List<Session>> byExercise = new LinkedHashMap<>();
        for (Workout w : workouts) {
            Map<String, Session> best = new HashMap<>();
            for (WorkoutSet s : w.getSets()) {
                if (s.getWeightKg() == null || s.getReps() == null || s.getReps() > 12 || s.getWeightKg().signum() <= 0) continue;
                double oneRm = TrainingService.epley(s.getWeightKg(), s.getReps()).doubleValue();
                best.merge(s.exerciseId(), new Session(w.getPerformedOn(), oneRm, s.getExerciseName()),
                    (a, b) -> b.oneRm() > a.oneRm() ? b : a);
            }
            best.forEach((id, session) -> byExercise.computeIfAbsent(id, k -> new ArrayList<>()).add(session));
        }
        List<CoachInput.Lift> lifts = new ArrayList<>();
        for (List<Session> sessions : byExercise.values()) {
            if (sessions.size() < 2) continue;
            sessions.sort(Comparator.comparing(Session::date));
            Session first = sessions.get(0), last = sessions.get(sessions.size() - 1);
            if (Math.abs(last.oneRm() - first.oneRm()) >= 1) {
                lifts.add(new CoachInput.Lift(last.name(), round(first.oneRm()), round(last.oneRm())));
            }
        }
        lifts.sort(Comparator.comparingDouble((CoachInput.Lift l) -> Math.abs(l.toKg() - l.fromKg())).reversed());
        return lifts.size() > MAX_LIFTS ? List.copyOf(lifts.subList(0, MAX_LIFTS)) : List.copyOf(lifts);
    }

    private static double round(double v) {
        return BigDecimal.valueOf(v).setScale(1, java.math.RoundingMode.HALF_UP).doubleValue();
    }
}
