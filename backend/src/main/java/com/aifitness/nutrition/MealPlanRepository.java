package com.aifitness.nutrition;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface MealPlanRepository extends JpaRepository<MealPlan, UUID> {

    Optional<MealPlan> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);

    java.util.List<MealPlan> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
