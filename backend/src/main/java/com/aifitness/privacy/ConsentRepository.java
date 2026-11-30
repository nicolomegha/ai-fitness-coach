package com.aifitness.privacy;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsentRepository extends JpaRepository<Consent, UUID> {

    Optional<Consent> findFirstByUserIdAndTypeOrderByCreatedAtDesc(UUID userId, String type);

    List<Consent> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
