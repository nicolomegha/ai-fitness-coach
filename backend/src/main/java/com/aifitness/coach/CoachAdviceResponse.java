package com.aifitness.coach;

import java.time.Instant;
import java.util.UUID;

/**
 * @param source          "RULES" (coach gratuito a regole) oppure "AI" (Claude)
 * @param nextAvailableAt da quando si può chiedere un nuovo consiglio
 */
public record CoachAdviceResponse(
    UUID id,
    Instant createdAt,
    String model,
    String source,
    CoachAdvice advice,
    Instant nextAvailableAt
) {}
