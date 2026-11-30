package com.aifitness.measurements;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BodyMeasurementRepository extends JpaRepository<BodyMeasurement, UUID> {

    /** Storico dell'utente, dal più recente (usa l'indice measurements_user_date). */
    List<BodyMeasurement> findByUserIdOrderByMeasuredAtDesc(UUID userId, Pageable page);

    /** Misurazioni dell'utente da {@code from} in poi, in ordine cronologico. */
    List<BodyMeasurement> findByUserIdAndMeasuredAtGreaterThanEqualOrderByMeasuredAtAsc(UUID userId, Instant from);

    /** Ultima misurazione con il peso: è il "peso attuale" dell'utente. */
    Optional<BodyMeasurement> findFirstByUserIdAndWeightKgIsNotNullOrderByMeasuredAtDesc(UUID userId);

    /** Cerca per id solo tra le misurazioni dell'utente: chi non ne è proprietario non la trova. */
    Optional<BodyMeasurement> findByIdAndUserId(UUID id, UUID userId);

    /** Tutte le misurazioni, per l'esportazione dei dati. */
    List<BodyMeasurement> findByUserIdOrderByMeasuredAtAsc(UUID userId);
}
