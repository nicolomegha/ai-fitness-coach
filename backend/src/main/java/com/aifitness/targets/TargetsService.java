package com.aifitness.targets;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.fitness.FitnessProfile;
import com.aifitness.fitness.FitnessProfileRepository;
import com.aifitness.measurements.BodyMeasurementRepository;
import com.aifitness.nutrition.FoodEntry;
import com.aifitness.nutrition.FoodEntryRepository;

/**
 * Obiettivi dell'utente calcolati al momento dal profilo: non vengono salvati, così seguono
 * sempre l'ultimo peso (il profilo è allineato all'ultima misurazione).
 */
@Service
public class TargetsService {

    private static final ZoneId ZONE = ZoneId.of("Europe/Rome");

    private final FitnessProfileRepository profiles;
    private final FoodEntryRepository food;
    private final BodyMeasurementRepository measurements;
    private final Clock clock;

    public TargetsService(FitnessProfileRepository profiles, FoodEntryRepository food,
                          BodyMeasurementRepository measurements, Clock clock) {
        this.profiles = profiles;
        this.food = food;
        this.measurements = measurements;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TargetCalculator.Targets targetsFor(UUID userId) {
        FitnessProfile p = profiles.findByUser_Id(userId).orElseThrow(ProfileRequiredException::new);

        List<String> missing = new ArrayList<>();
        if (p.getSex() == null) missing.add("sex");
        if (p.getActivityLevel() == null) missing.add("activityLevel");
        if (!missing.isEmpty()) throw new ProfileIncompleteException(missing);

        return calculate(userId, p);
    }

    /**
     * Come {@link #targetsFor}, ma vuoto se il profilo manca o è incompleto. Da usare dentro altre
     * transazioni: un'eccezione, anche se gestita, segnerebbe la transazione da annullare.
     */
    @Transactional(readOnly = true)
    public Optional<TargetCalculator.Targets> findTargets(UUID userId) {
        return profiles.findByUser_Id(userId)
            .filter(p -> p.getSex() != null && p.getActivityLevel() != null)
            .map(p -> calculate(userId, p));
    }

    private TargetCalculator.Targets calculate(UUID userId, FitnessProfile p) {
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        return TargetCalculator.calculate(
            new TargetCalculator.Input(
                p.getSex(),
                p.getBirthDate(),
                p.getHeightCm(),
                p.getWeightKg(),
                p.getActivityLevel(),
                p.getTrainingDaysPerWeek(),
                p.getFitnessGoal()),
            today,
            observed(userId, today).orElse(null));
    }

    /** Fabbisogno osservato da diario alimentare e pesate delle ultime settimane, se i dati bastano. */
    Optional<EnergyBalance.Observed> observed(UUID userId, LocalDate today) {
        LocalDate from = today.minusDays(EnergyBalance.WINDOW_DAYS);
        Map<LocalDate, Double> kcalByDay = new HashMap<>();
        for (FoodEntry e : food.findByUserIdAndEatenOnBetweenOrderByEatenOnAsc(userId, from, today.minusDays(1))) {
            kcalByDay.merge(e.getEatenOn(), e.getKcal().doubleValue(), Double::sum);
        }
        if (kcalByDay.size() < EnergyBalance.MIN_LOGGED_DAYS) return Optional.empty(); // evita la query delle pesate

        List<EnergyBalance.Weight> weights = measurements
            .findByUserIdAndMeasuredAtGreaterThanEqualOrderByMeasuredAtAsc(userId, from.atStartOfDay(ZONE).toInstant())
            .stream()
            .filter(m -> m.getWeightKg() != null)
            .map(m -> new EnergyBalance.Weight(LocalDate.ofInstant(m.getMeasuredAt(), ZONE), m.getWeightKg().doubleValue()))
            .toList();
        return EnergyBalance.observe(kcalByDay, weights, today);
    }

    public static class ProfileRequiredException extends RuntimeException {
        public ProfileRequiredException() {
            super("Fitness profile required");
        }
    }

    public static class ProfileIncompleteException extends RuntimeException {
        private final List<String> missing;

        public ProfileIncompleteException(List<String> missing) {
            super("Fitness profile incomplete: " + missing);
            this.missing = List.copyOf(missing);
        }

        public List<String> missing() {
            return missing;
        }
    }
}
