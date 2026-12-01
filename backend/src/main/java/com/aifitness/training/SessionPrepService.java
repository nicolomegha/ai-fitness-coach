package com.aifitness.training;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.training.TrainingDtos.SetResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Prepara una sessione del piano per la modalità allenamento: per ogni esercizio le serie dell'ultima volta e il
 * suggerimento di progressione ({@link Progression}).
 */
@Service
public class SessionPrepService {

    /** Quanto indietro cercare l'ultima volta di un esercizio. */
    static final int LOOKBACK_DAYS = 180;

    private final TrainingPlanRepository plans;
    private final WorkoutRepository workouts;
    private final ExerciseCatalog catalog;
    private final TrainingService training;
    private final ObjectMapper json;

    public SessionPrepService(TrainingPlanRepository plans, WorkoutRepository workouts, ExerciseCatalog catalog,
                              TrainingService training, ObjectMapper json) {
        this.plans = plans;
        this.workouts = workouts;
        this.catalog = catalog;
        this.training = training;
        this.json = json;
    }

    public record LastTime(LocalDate date, List<SetResponse> sets) {}

    public record PrepExercise(String exerciseKey, String name, String type, int sets, String reps, int restSec,
                               String notes, LastTime last, Progression.Suggestion suggestion) {}

    public record SessionPrep(UUID planId, int day, String name, String sessionType, Integer minutes,
                              List<PrepExercise> exercises) {}

    @Transactional(readOnly = true)
    public SessionPrep prepare(UUID userId, UUID planId, int day) {
        TrainingPlan plan = (planId == null ? plans.findFirstByUserIdOrderByCreatedAtDesc(userId) : plans.findByIdAndUserId(planId, userId))
            .orElseThrow(PlanNotFoundException::new);
        PlanContent content;
        try {
            content = json.readValue(plan.getContent(), PlanContent.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Corrupted plan " + plan.getId(), e);
        }
        PlanContent.Session session = content.sessions().stream().filter(s -> s.day() == day).findFirst()
            .orElseThrow(PlanNotFoundException::new);

        LocalDate today = training.today();
        // Dal più recente: la prima occorrenza di un esercizio è l'ultima volta che è stato fatto.
        List<Workout> history = workouts.findWithSets(userId, today.minusDays(LOOKBACK_DAYS), today).stream()
            .sorted(Comparator.comparing(Workout::getPerformedOn).thenComparing(Workout::getCreatedAt).reversed())
            .toList();

        List<PrepExercise> out = new ArrayList<>();
        for (PlanContent.PlanExercise e : session.exercises()) {
            String id = e.exerciseKey() != null ? e.exerciseKey() : "custom:" + e.name().trim().toLowerCase();
            String type = Optional.ofNullable(e.exerciseKey()).flatMap(catalog::find).map(ExerciseCatalog.Exercise::type).orElse(null);
            LastTime last = lastTime(history, id);
            out.add(new PrepExercise(e.exerciseKey(), e.name(), type, e.sets(), e.reps(), e.restSec(), e.notes(), last,
                Progression.suggest(type, e.reps(), last == null ? List.of() : last.sets())));
        }
        return new SessionPrep(plan.getId(), session.day(), session.name(), session.type(), session.minutes(), out);
    }

    private static LastTime lastTime(List<Workout> history, String exerciseId) {
        for (Workout w : history) {
            List<SetResponse> sets = w.getSets().stream()
                .filter(s -> s.exerciseId().equals(exerciseId))
                .sorted(Comparator.comparingInt(WorkoutSet::getPosition))
                .map(s -> new SetResponse(s.getReps(), s.getWeightKg(), s.getDurationSec(), s.getDistanceKm()))
                .toList();
            if (!sets.isEmpty()) return new LastTime(w.getPerformedOn(), sets);
        }
        return null;
    }

    public static class PlanNotFoundException extends RuntimeException {
        public PlanNotFoundException() {
            super("Plan or session not found");
        }
    }
}
