package com.aifitness.measurements;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record MeasurementResponse(
    UUID id,
    Instant measuredAt,
    BigDecimal weightKg,
    BigDecimal waistCm,
    BigDecimal hipCm,
    BigDecimal chestCm,
    Instant createdAt
) {

    public static MeasurementResponse from(BodyMeasurement m) {
        return new MeasurementResponse(
            m.getId(),
            m.getMeasuredAt(),
            m.getWeightKg(),
            m.getWaistCm(),
            m.getHipCm(),
            m.getChestCm(),
            m.getCreatedAt()
        );
    }
}
