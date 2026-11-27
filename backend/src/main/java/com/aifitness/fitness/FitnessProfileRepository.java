
package com.aifitness.fitness;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface FitnessProfileRepository
        extends JpaRepository<FitnessProfile, UUID> {

    Optional<FitnessProfile> findByUser_Id(UUID userId);

    boolean existsByUser_Id(UUID userId);
}
