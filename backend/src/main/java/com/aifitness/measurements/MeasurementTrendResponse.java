package com.aifitness.measurements;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Andamento delle misurazioni negli ultimi {@code days} giorni (da {@code from} a ora).
 * Ogni metrica è {@code null} se nel periodo non ci sono valori per quella metrica.
 */
public record MeasurementTrendResponse(
    int days,
    Instant from,
    MetricTrend weightKg,
    MetricTrend waistCm,
    MetricTrend hipCm,
    MetricTrend chestCm
) {

    /**
     * @param start  primo valore del periodo
     * @param latest ultimo valore del periodo
     * @param change {@code latest - start} (negativo = in calo)
     * @param count  quante misurazioni del periodo hanno questa metrica
     */
    public record MetricTrend(
        BigDecimal start,
        Instant startAt,
        BigDecimal latest,
        Instant latestAt,
        BigDecimal change,
        int count
    ) {}
}
