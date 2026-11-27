package com.aifitness.coach;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Il testo inviato a Claude contiene solo dati, nel formato atteso. */
class CoachPromptTest {

    @Test
    void rendersProfileAndMeasurements() {
        String text = CoachPrompt.render(new CoachInput(
            LocalDate.of(2026, 11, 27), 31, 180, new BigDecimal("78.40"), "WEIGHT_LOSS", "INTERMEDIATE", 3,
            List.of(
                new CoachInput.Point(LocalDate.of(2026, 11, 1), new BigDecimal("80.00"), new BigDecimal("90.0"), null, null),
                new CoachInput.Point(LocalDate.of(2026, 11, 26), new BigDecimal("78.40"), null, null, null))));

        org.junit.jupiter.api.Assertions.assertTrue(text.contains("Data di oggi: 2026-11-27"), text);
        org.junit.jupiter.api.Assertions.assertTrue(text.contains("obiettivo: perdere peso"), text);
        org.junit.jupiter.api.Assertions.assertTrue(text.contains("esperienza: intermedio"), text);
        org.junit.jupiter.api.Assertions.assertTrue(text.contains("2026-11-01 | 80 | 90 | - | -"), text);
        org.junit.jupiter.api.Assertions.assertTrue(text.contains("2026-11-26 | 78.4 | - | - | -"), text);
    }

    @Test
    void saysWhenThereAreNoMeasurements() {
        String text = CoachPrompt.render(new CoachInput(
            LocalDate.of(2026, 11, 27), 31, 180, new BigDecimal("78"), "MAINTENANCE", "BEGINNER", 2, List.of()));
        org.junit.jupiter.api.Assertions.assertTrue(text.contains("nessuna"), text);
    }
}
