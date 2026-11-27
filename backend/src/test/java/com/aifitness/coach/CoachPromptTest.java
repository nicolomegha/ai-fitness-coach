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
    void rendersNutritionAndTraining() {
        CoachInput base = new CoachInput(
            LocalDate.of(2026, 11, 27), 31, 180, new BigDecimal("78"), "MUSCLE_GAIN", "BEGINNER", 3, List.of());
        String text = CoachPrompt.render(base.with(
            new CoachInput.Nutrition(7, 5, 2310.4, 121.6, 260, 80, 2560, 132, 2330, "OBSERVED"),
            new CoachInput.Training(4, 2.5, 1, 3, 3, 1, List.of(new CoachInput.Lift("Squat con bilanciere", 76, 81.7)),
                LocalDate.of(2026, 11, 25))));

        org.junit.jupiter.api.Assertions.assertTrue(text.contains("obiettivi giornalieri dell'app: 2560 kcal, 132 g di proteine"), text);
        org.junit.jupiter.api.Assertions.assertTrue(text.contains("osservato dai pasti registrati e dal peso"), text);
        org.junit.jupiter.api.Assertions.assertTrue(text.contains("diario: 5 giorni registrati su 7; media 2310.4 kcal, proteine 121.6 g"), text);
        org.junit.jupiter.api.Assertions.assertTrue(text.contains("media ultime 4 settimane: 2.5 a settimana (obiettivo 3)"), text);
        org.junit.jupiter.api.Assertions.assertTrue(text.contains("sessioni del piano fatte 1 su 3"), text);
        org.junit.jupiter.api.Assertions.assertTrue(text.contains("Squat con bilanciere: massimale stimato da 76 a 81.7 kg"), text);
    }

    @Test
    void saysWhenThereAreNoMeasurements() {
        String text = CoachPrompt.render(new CoachInput(
            LocalDate.of(2026, 11, 27), 31, 180, new BigDecimal("78"), "MAINTENANCE", "BEGINNER", 2, List.of()));
        org.junit.jupiter.api.Assertions.assertTrue(text.contains("nessuna"), text);
    }
}
