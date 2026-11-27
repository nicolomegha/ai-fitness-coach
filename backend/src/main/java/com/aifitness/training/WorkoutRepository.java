package com.aifitness.training;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WorkoutRepository extends JpaRepository<Workout, UUID> {

    /** Allenamenti di un intervallo con le serie già caricate (una sola query). */
    @Query("select distinct w from Workout w left join fetch w.sets "
        + "where w.userId = :userId and w.performedOn between :from and :to "
        + "order by w.performedOn desc, w.createdAt desc")
    List<Workout> findWithSets(@Param("userId") UUID userId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    Optional<Workout> findByIdAndUserId(UUID id, UUID userId);
}
