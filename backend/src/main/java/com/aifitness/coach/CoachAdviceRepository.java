package com.aifitness.coach;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CoachAdviceRepository extends JpaRepository<CoachAdviceEntity, UUID> {

    Optional<CoachAdviceEntity> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);

    java.util.List<CoachAdviceEntity> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
