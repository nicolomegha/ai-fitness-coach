package com.aifitness.targets;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.fitness.FitnessProfile;
import com.aifitness.fitness.FitnessProfileRepository;

/**
 * Obiettivi dell'utente calcolati al momento dal profilo: non vengono salvati, così seguono
 * sempre l'ultimo peso (il profilo è allineato all'ultima misurazione).
 */
@Service
public class TargetsService {

    private final FitnessProfileRepository profiles;
    private final Clock clock;

    public TargetsService(FitnessProfileRepository profiles, Clock clock) {
        this.profiles = profiles;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TargetCalculator.Targets targetsFor(UUID userId) {
        FitnessProfile p = profiles.findByUser_Id(userId).orElseThrow(ProfileRequiredException::new);

        List<String> missing = new ArrayList<>();
        if (p.getSex() == null) missing.add("sex");
        if (p.getActivityLevel() == null) missing.add("activityLevel");
        if (!missing.isEmpty()) throw new ProfileIncompleteException(missing);

        return calculate(p);
    }

    /**
     * Come {@link #targetsFor}, ma vuoto se il profilo manca o è incompleto. Da usare dentro altre
     * transazioni: un'eccezione, anche se gestita, segnerebbe la transazione da annullare.
     */
    @Transactional(readOnly = true)
    public Optional<TargetCalculator.Targets> findTargets(UUID userId) {
        return profiles.findByUser_Id(userId)
            .filter(p -> p.getSex() != null && p.getActivityLevel() != null)
            .map(this::calculate);
    }

    private TargetCalculator.Targets calculate(FitnessProfile p) {
        return TargetCalculator.calculate(
            new TargetCalculator.Input(
                p.getSex(),
                p.getBirthDate(),
                p.getHeightCm(),
                p.getWeightKg(),
                p.getActivityLevel(),
                p.getTrainingDaysPerWeek(),
                p.getFitnessGoal()),
            LocalDate.now(clock));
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
