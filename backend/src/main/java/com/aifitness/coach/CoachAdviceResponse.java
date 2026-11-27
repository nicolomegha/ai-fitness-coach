package com.aifitness.coach;

import java.time.Instant;
import java.util.UUID;

/**
 * @param nextAvailableAt da quando si può chiedere un nuovo consiglio
 */
public record CoachAdviceResponse(
    UUID id,
    Instant createdAt,
    String model,
    CoachAdvice advice,
    Instant nextAvailableAt
) {}
