package com.aifitness.checkin;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.fitness.FitnessProfile;
import com.aifitness.fitness.FitnessProfileRepository;
import com.aifitness.measurements.BodyMeasurement;
import com.aifitness.measurements.BodyMeasurementRepository;
import com.aifitness.nutrition.FoodEntry;
import com.aifitness.nutrition.FoodEntryRepository;
import com.aifitness.nutrition.MealPlanContent;
import com.aifitness.nutrition.MealPlanRepository;
import com.aifitness.targets.TargetCalculator;
import com.aifitness.targets.TargetsService;
import com.aifitness.training.Workout;
import com.aifitness.training.WorkoutRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Check-in della settimana conclusa: calcolato e salvato la prima volta che serve. */
@Service
public class CheckInService {

    static final ZoneId ZONE = ZoneId.of("Europe/Rome");

    private final WeeklyCheckInRepository checkins;
    private final FitnessProfileRepository profiles;
    private final FoodEntryRepository food;
    private final BodyMeasurementRepository measurements;
    private final WorkoutRepository workouts;
    private final MealPlanRepository mealPlans;
    private final TargetsService targets;
    private final ObjectMapper json;
    private final Clock clock;

    public CheckInService(WeeklyCheckInRepository checkins, FitnessProfileRepository profiles, FoodEntryRepository food,
                          BodyMeasurementRepository measurements, WorkoutRepository workouts, MealPlanRepository mealPlans,
                          TargetsService targets, ObjectMapper json, Clock clock) {
        this.checkins = checkins;
        this.profiles = profiles;
        this.food = food;
        this.measurements = measurements;
        this.workouts = workouts;
        this.mealPlans = mealPlans;
        this.targets = targets;
        this.json = json;
        this.clock = clock;
    }

    public record CheckInResponse(CheckInCalculator.CheckIn checkIn, boolean seen, Instant createdAt) {}

    /** Settimana più recente conclusa: da lunedì a domenica scorsi. */
    public LocalDate lastWeekStart() {
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        return today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1);
    }

    @Transactional
    public Optional<CheckInResponse> latest(UUID userId) {
        FitnessProfile profile = profiles.findByUser_Id(userId).orElse(null);
        Optional<TargetCalculator.Targets> t = targets.findTargets(userId);
        if (profile == null || t.isEmpty()) return Optional.empty();
        LocalDate week = lastWeekStart();
        WeeklyCheckIn stored = checkins.findByUserIdAndWeekStart(userId, week).orElse(null);
        if (stored == null) {
            CheckInCalculator.CheckIn computed = compute(userId, profile, t.get(), week);
            checkins.insertIfAbsent(userId, week, write(computed));
            stored = checkins.findByUserIdAndWeekStart(userId, week).orElseThrow();
        }
        return Optional.of(toResponse(stored));
    }

    @Transactional
    public boolean markSeen(UUID userId, LocalDate weekStart) {
        return checkins.findByUserIdAndWeekStart(userId, weekStart).map(c -> {
            if (c.seenAt == null) c.seenAt = clock.instant();
            return true;
        }).orElse(false);
    }

    @Transactional(readOnly = true)
    public List<CheckInResponse> history(UUID userId) {
        return checkins.findTop12ByUserIdOrderByWeekStartDesc(userId).stream().map(this::toResponse).toList();
    }

    CheckInCalculator.CheckIn compute(UUID userId, FitnessProfile profile, TargetCalculator.Targets t, LocalDate week) {
        LocalDate end = week.plusDays(6);
        double[] kcal = new double[7];
        double[] protein = new double[7];
        for (FoodEntry e : food.findByUserIdAndEatenOnBetweenOrderByEatenOnAsc(userId, week, end)) {
            int i = (int) (e.getEatenOn().toEpochDay() - week.toEpochDay());
            kcal[i] += e.getKcal() == null ? 0 : e.getKcal().doubleValue();
            protein[i] += e.getProteinG() == null ? 0 : e.getProteinG().doubleValue();
        }

        Instant prevStart = week.minusDays(7).atStartOfDay(ZONE).toInstant();
        Instant weekStart = week.atStartOfDay(ZONE).toInstant();
        Instant weekEnd = end.plusDays(1).atStartOfDay(ZONE).toInstant();
        List<Double> current = new ArrayList<>();
        List<Double> previous = new ArrayList<>();
        for (BodyMeasurement m : measurements.findByUserIdAndMeasuredAtGreaterThanEqualOrderByMeasuredAtAsc(userId, prevStart)) {
            if (m.getWeightKg() == null || !m.getMeasuredAt().isBefore(weekEnd)) continue;
            (m.getMeasuredAt().isBefore(weekStart) ? previous : current).add(m.getWeightKg().doubleValue());
        }

        List<Workout> done = workouts.findWithSets(userId, week, end);
        int minutes = done.stream().mapToInt(w -> w.getDurationMin() == null ? 0 : w.getDurationMin()).sum();

        Integer previousCalories = checkins.findFirstByUserIdAndWeekStartBeforeOrderByWeekStartDesc(userId, week)
            .map(c -> read(c.content).targets().calories()).orElse(null);
        Integer menuKcal = mealPlans.findFirstByUserIdOrderByCreatedAtDesc(userId).map(p -> {
            try {
                MealPlanContent content = json.readValue(p.getContent(), MealPlanContent.class);
                return (int) Math.round(content.days().stream().mapToInt(MealPlanContent.Day::targetKcal).average().orElse(0));
            } catch (JsonProcessingException e) {
                return null;
            }
        }).filter(v -> v > 0).orElse(null);

        return CheckInCalculator.calculate(new CheckInCalculator.Input(week, profile.getFitnessGoal(), kcal, protein, current,
            previous, done.size(), profile.getTrainingDaysPerWeek(), minutes, t.calories(), t.proteinG(), t.tdeeSource(),
            t.observedTdeeKcal(), t.expectedWeeklyChangeKg(), previousCalories, menuKcal));
    }

    private CheckInResponse toResponse(WeeklyCheckIn c) {
        return new CheckInResponse(read(c.content), c.seenAt != null, c.createdAt);
    }

    private String write(CheckInCalculator.CheckIn c) {
        try {
            return json.writeValueAsString(c);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private CheckInCalculator.CheckIn read(String content) {
        try {
            return json.readValue(content, CheckInCalculator.CheckIn.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Corrupted check-in", e);
        }
    }
}
