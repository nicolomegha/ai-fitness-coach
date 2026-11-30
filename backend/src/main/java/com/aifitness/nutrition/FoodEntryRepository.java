package com.aifitness.nutrition;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface FoodEntryRepository extends JpaRepository<FoodEntry, UUID> {

    List<FoodEntry> findByUserIdAndEatenOnOrderByCreatedAtAsc(UUID userId, LocalDate eatenOn);

    List<FoodEntry> findByUserIdAndEatenOnBetweenOrderByEatenOnAsc(UUID userId, LocalDate from, LocalDate to);

    /** Ultimi inserimenti, per proporre gli alimenti già usati. */
    List<FoodEntry> findTop100ByUserIdOrderByCreatedAtDesc(UUID userId);

    Optional<FoodEntry> findByIdAndUserId(UUID id, UUID userId);

    /** Tutto il diario, per l'esportazione dei dati. */
    List<FoodEntry> findByUserIdOrderByEatenOnAscCreatedAtAsc(UUID userId);
}
