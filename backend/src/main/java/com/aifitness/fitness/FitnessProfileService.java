
package com.aifitness.fitness;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.auth.User;
import com.aifitness.auth.UserRepository;

@Service
public class FitnessProfileService {

    private final FitnessProfileRepository profiles;
    private final UserRepository users;

    public FitnessProfileService(
            FitnessProfileRepository profiles,
            UserRepository users
    ) {
        this.profiles = profiles;
        this.users = users;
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

        FitnessProfile saved = profiles.saveAndFlush(profile);

        return FitnessProfileResponse.from(saved);
    }
}
