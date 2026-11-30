package com.aifitness.training;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TrainingPlanRepository extends JpaRepository<TrainingPlan, UUID> {

    Optional<TrainingPlan> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);

    Optional<TrainingPlan> findByIdAndUserId(UUID id, UUID userId);

    java.util.List<TrainingPlan> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
