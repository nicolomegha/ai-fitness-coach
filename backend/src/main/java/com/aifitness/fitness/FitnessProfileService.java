
package com.aifitness.fitness;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.auth.User;
import com.aifitness.auth.UserRepository;
import com.aifitness.measurements.BodyMeasurement;
import com.aifitness.measurements.BodyMeasurementRepository;

@Service
public class FitnessProfileService {

    private final FitnessProfileRepository profiles;
    private final UserRepository users;
    private final BodyMeasurementRepository measurements;
    private final Clock clock;

    public FitnessProfileService(
            FitnessProfileRepository profiles,
            UserRepository users,
            BodyMeasurementRepository measurements,
            Clock clock
    ) {
        this.profiles = profiles;
        this.users = users;
        this.measurements = measurements;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Optional<FitnessProfileResponse> findProfile(UUID userId) {

        if (userId == null) {
            throw new IllegalArgumentException(
                "User ID cannot be null"
            );
        }

        return profiles
            .findByUser_Id(userId)
            .map(FitnessProfileResponse::from);
    }

    @Transactional
    public FitnessProfileResponse saveProfile(
            UUID userId,
            FitnessProfileRequest request
    ) {

        if (userId == null) {
            throw new IllegalArgumentException(
                "User ID cannot be null"
            );
        }

        if (request == null) {
            throw new IllegalArgumentException(
                "Fitness profile request cannot be null"
            );
        }

        FitnessProfile profile = profiles
            .findByUser_Id(userId)
            .orElseGet(() -> {

                User user = users.findById(userId)
                    .orElseThrow(() ->
                        new IllegalArgumentException(
                            "User not found"
                        )
                    );

                return new FitnessProfile(user);
            });

        profile.setHeightCm(request.heightCm());
        profile.setWeightKg(request.weightKg());
        profile.setBirthDate(request.birthDate());
        profile.setFitnessGoal(request.fitnessGoal());
        profile.setExperienceLevel(request.experienceLevel());
        profile.setTrainingDaysPerWeek(
            request.trainingDaysPerWeek()
        );
        profile.setSex(request.sex());
        profile.setActivityLevel(request.activityLevel());
        // Preferenze alimentari facoltative: se non arrivano restano quelle già salvate.
        if (request.dietType() != null) profile.setDietType(request.dietType());
        if (request.excludedFoods() != null) profile.setExcludedFoods(request.excludedFoods());
        if (request.mealsPerDay() != null) profile.setMealsPerDay(request.mealsPerDay());

        FitnessProfile saved = profiles.saveAndFlush(profile);

        recordWeightIfChanged(userId, request.weightKg());

        return FitnessProfileResponse.from(saved);
    }

    /**
     * Le misurazioni sono la fonte di verità del peso: un peso nuovo inserito dal profilo
     * (es. all'onboarding) diventa una misurazione di adesso, così compare anche nel grafico.
     */
    private void recordWeightIfChanged(UUID userId, BigDecimal weightKg) {
        boolean sameAsLatest = measurements
            .findFirstByUserIdAndWeightKgIsNotNullOrderByMeasuredAtDesc(userId)
            .map(latest -> latest.getWeightKg().compareTo(weightKg) == 0)
            .orElse(false);

        if (!sameAsLatest) {
            measurements.save(new BodyMeasurement(userId, clock.instant(), weightKg, null, null, null));
        }
    }
}
