package com.aifitness.overview;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.coach.CoachAdvice;
import com.aifitness.coach.CoachService;
import com.aifitness.fitness.FitnessProfileRepository;
import com.aifitness.measurements.BodyMeasurement;
import com.aifitness.measurements.BodyMeasurementRepository;
import com.aifitness.nutrition.FoodEntry;
import com.aifitness.nutrition.FoodEntryRepository;
import com.aifitness.nutrition.NutritionDtos.Totals;
import com.aifitness.targets.TargetCalculator;
import com.aifitness.targets.TargetsService;
import com.aifitness.training.PlanContent;
import com.aifitness.training.PlanService;
import com.aifitness.training.TrainingDtos.PlanState;
import com.aifitness.training.Workout;
import com.aifitness.training.WorkoutRepository;

/**
 * Panoramica per la pagina iniziale: oggi (pasti, prossimo allenamento, peso, consiglio del coach)
 * e gli ultimi 7 giorni, in una sola risposta.
 */
@Service
public class OverviewService {

    static final ZoneId ZONE = ZoneId.of("Europe/Rome");
    static final int DAYS = 7;
    /** Per la serie di giorni registrati di fila si guarda al massimo così indietro. */
    static final int STREAK_LOOKBACK = 60;

    private final FitnessProfileRepository profiles;
    private final FoodEntryRepository food;
    private final WorkoutRepository workouts;
    private final BodyMeasurementRepository measurements;
    private final TargetsService targets;
    private final PlanService plans;
    private final CoachService coach;
    private final Clock clock;

    public OverviewService(FitnessProfileRepository profiles, FoodEntryRepository food, WorkoutRepository workouts,
                           BodyMeasurementRepository measurements, TargetsService targets, PlanService plans,
                           CoachService coach, Clock clock) {
        this.profiles = profiles;
        this.food = food;
        this.workouts = workouts;
        this.measurements = measurements;
        this.targets = targets;
        this.plans = plans;
        this.coach = coach;
        this.clock = clock;
    }

    public record NextSession(UUID planId, int day, String name, String focus, int exercises) {}

    /**
     * @param next sessione del piano da fare; {@code null} senza piano o se la settimana è completa
     */
    public record Week(LocalDate weekStart, LocalDate weekEnd, int sessionsThisWeek, Integer targetPerWeek,
                       int planSessions, List<Integer> completedPlanDays, NextSession next) {}

    /** @param change7dKg rispetto all'ultima pesata di almeno 7 giorni prima; {@code null} se non c'è */
    public record Weight(BigDecimal latestKg, LocalDate latestDate, BigDecimal change7dKg) {}

    /** Un giorno della settimana; {@code kcal} è {@code null} se quel giorno non ci sono pasti registrati. */
    public record Day(LocalDate date, BigDecimal kcal, BigDecimal proteinG, int entries, int workouts, int minutes,
                      BigDecimal weightKg) {}

    public record CoachTip(String summary, String title, String detail, java.time.Instant createdAt) {}

    public record OverviewResponse(
        LocalDate today,
        boolean hasProfile,
        TargetCalculator.Targets targets,
        Totals todayNutrition,
        int todayEntries,
        Week week,
        Weight weight,
        List<Day> days,
        /** Giorni di fila con almeno un pasto registrato, fino a oggi (o fino a ieri se oggi è ancora vuoto). */
        int loggingStreak,
        CoachTip coach
    ) {}

    @Transactional(readOnly = true)
    public OverviewResponse overview(UUID userId) {
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        LocalDate from = today.minusDays(DAYS - 1L);

        List<FoodEntry> entries = food.findByUserIdAndEatenOnBetweenOrderByEatenOnAsc(userId, today.minusDays(STREAK_LOOKBACK), today);
        Map<LocalDate, List<FoodEntry>> foodByDay = new HashMap<>();
        entries.forEach(e -> foodByDay.computeIfAbsent(e.getEatenOn(), d -> new ArrayList<>()).add(e));

        Map<LocalDate, List<Workout>> workoutsByDay = new HashMap<>();
        workouts.findWithSets(userId, from, today)
            .forEach(w -> workoutsByDay.computeIfAbsent(w.getPerformedOn(), d -> new ArrayList<>()).add(w));

        List<BodyMeasurement> recentWeights = measurements
            .findByUserIdAndMeasuredAtGreaterThanEqualOrderByMeasuredAtAsc(userId, today.minusDays(30).atStartOfDay(ZONE).toInstant())
            .stream().filter(m -> m.getWeightKg() != null).toList();
        Map<LocalDate, BigDecimal> weightByDay = new HashMap<>();
        recentWeights.forEach(m -> weightByDay.put(LocalDate.ofInstant(m.getMeasuredAt(), ZONE), m.getWeightKg()));

        List<Day> days = new ArrayList<>();
        for (int i = 0; i < DAYS; i++) {
            LocalDate d = from.plusDays(i);
            List<FoodEntry> dayFood = foodByDay.getOrDefault(d, List.of());
            Totals t = Totals.of(dayFood);
            List<Workout> dayWorkouts = workoutsByDay.getOrDefault(d, List.of());
            days.add(new Day(d, dayFood.isEmpty() ? null : t.kcal(), dayFood.isEmpty() ? null : t.proteinG(), dayFood.size(),
                dayWorkouts.size(),
                dayWorkouts.stream().mapToInt(w -> w.getDurationMin() == null ? 0 : w.getDurationMin()).sum(),
                weightByDay.get(d)));
        }

        List<FoodEntry> todayFood = foodByDay.getOrDefault(today, List.of());
        return new OverviewResponse(
            today,
            profiles.findByUser_Id(userId).isPresent(),
            targets.findTargets(userId).orElse(null),
            Totals.of(todayFood),
            todayFood.size(),
            week(plans.state(userId)),
            weight(userId, recentWeights),
            days,
            streak(foodByDay, today),
            coach.latest(userId).map(a -> tip(a.advice(), a.createdAt())).orElse(null));
    }

    static Week week(PlanState s) {
        NextSession next = null;
        int sessions = 0;
        if (s.plan() != null) {
            List<PlanContent.Session> all = s.plan().content().sessions();
            sessions = all.size();
            next = all.stream()
                .filter(x -> !s.completedPlanDays().contains(x.day()))
                .findFirst()
                .map(x -> new NextSession(s.plan().id(), x.day(), x.name(), x.focus(), x.exercises().size()))
                .orElse(null);
        }
        return new Week(s.weekStart(), s.weekEnd(), s.sessionsThisWeek(), s.targetPerWeek(), sessions,
            s.completedPlanDays(), next);
    }

    /** @param recentWeights pesate degli ultimi 30 giorni, in ordine cronologico */
    private Weight weight(UUID userId, List<BodyMeasurement> recentWeights) {
        return measurements.findFirstByUserIdAndWeightKgIsNotNullOrderByMeasuredAtDesc(userId).map(latest -> {
            LocalDate latestDate = LocalDate.ofInstant(latest.getMeasuredAt(), ZONE);
            // Confronto con l'ultima pesata di almeno 7 giorni prima dell'ultima, entro 30 giorni da oggi.
            BigDecimal change = recentWeights.stream()
                .filter(m -> ChronoUnit.DAYS.between(LocalDate.ofInstant(m.getMeasuredAt(), ZONE), latestDate) >= 7)
                .reduce((a, b) -> b)
                .map(m -> latest.getWeightKg().subtract(m.getWeightKg()).setScale(1, RoundingMode.HALF_UP))
                .orElse(null);
            return new Weight(latest.getWeightKg(), latestDate, change);
        }).orElse(null);
    }

    static int streak(Map<LocalDate, ?> loggedDays, LocalDate today) {
        LocalDate d = loggedDays.containsKey(today) ? today : today.minusDays(1);
        int n = 0;
        while (loggedDays.containsKey(d) && n < STREAK_LOOKBACK) {
            n++;
            d = d.minusDays(1);
        }
        return n;
    }

    private static CoachTip tip(CoachAdvice a, java.time.Instant createdAt) {
        CoachAdvice.Suggestion first = a.suggestions().isEmpty() ? null : a.suggestions().get(0);
        return new CoachTip(a.summary(), first == null ? null : first.title(), first == null ? null : first.detail(), createdAt);
    }
}
