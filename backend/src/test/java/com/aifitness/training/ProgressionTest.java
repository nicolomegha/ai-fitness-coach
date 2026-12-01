package com.aifitness.training;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.aifitness.training.TrainingDtos.SetResponse;

class ProgressionTest {

    private static SetResponse s(int reps, String kg) {
        return new SetResponse(reps, kg == null ? null : new BigDecimal(kg), null, null);
    }

    private static SetResponse t(int sec) {
        return new SetResponse(null, null, sec, null);
    }

    @Test
    void parsesPlanRanges() {
        assertEquals(new Progression.Range(8, 12, false), Progression.parse("8-12"));
        assertEquals(new Progression.Range(10, 10, false), Progression.parse("10"));
        assertEquals(new Progression.Range(8, 10, false), Progression.parse("8-10 per lato"));
        assertEquals(new Progression.Range(30, 45, true), Progression.parse("30-45 s"));
        assertNull(Progression.parse("20 min"));
        assertNull(Progression.parse("5 giri"));
        assertNull(Progression.parse("50 m"));
        assertNull(Progression.parse("1 min veloce"));
        assertNull(Progression.parse(null));
    }

    @Test
    void allSetsAtTheTopOfTheRangeAddWeight() {
        var heavy = Progression.suggest("STRENGTH", "8-12", List.of(s(12, "60"), s(12, "60"), s(12, "60")));
        assertEquals(new BigDecimal("62.5"), heavy.weightKg());
        assertEquals(8, heavy.reps());
        assertTrue(heavy.text().contains("62,5 kg"), heavy.text());

        // Carichi leggeri (manubri): +1 kg.
        var light = Progression.suggest("STRENGTH", "10-15", List.of(s(15, "8"), s(16, "8")));
        assertEquals(new BigDecimal("9"), light.weightKg());
    }

    @Test
    void otherwiseSameWeightAndOneMoreRep() {
        var more = Progression.suggest("STRENGTH", "8-12", List.of(s(10, "60"), s(9, "60"), s(9, "60")));
        assertEquals(new BigDecimal("60"), more.weightKg());
        assertEquals(10, more.reps());
        // Conta solo il carico più alto (le serie di riscaldamento non frenano la progressione).
        var warmup = Progression.suggest("STRENGTH", "8-12", List.of(s(5, "40"), s(12, "60"), s(12, "60")));
        assertEquals(new BigDecimal("62.5"), warmup.weightKg());
        // Molto sotto il minimo: si resta e si consolida.
        var low = Progression.suggest("STRENGTH", "8-12", List.of(s(5, "80"), s(4, "80")));
        assertEquals(new BigDecimal("80"), low.weightKg());
        assertTrue(low.text().startsWith("Resta a 80 kg"), low.text());
    }

    @Test
    void bodyweightTimedAndFirstTime() {
        var bw = Progression.suggest("BODYWEIGHT", "8-15", List.of(s(9, null), s(8, null)));
        assertNull(bw.weightKg());
        assertEquals(9, bw.reps());
        var bwTop = Progression.suggest("BODYWEIGHT", "8-15", List.of(s(15, null), s(15, null)));
        assertTrue(bwTop.text().contains("più difficile"));

        var plank = Progression.suggest("CARDIO", "30-45 s", List.of(t(35), t(30)));
        assertEquals(35, plank.durationSec());
        var plankTop = Progression.suggest("CARDIO", "30-45 s", List.of(t(45), t(50)));
        assertEquals(50, plankTop.durationSec());

        var first = Progression.suggest("STRENGTH", "6-8", List.of());
        assertEquals(6, first.reps());
        assertTrue(first.text().startsWith("Prima volta"));
        assertNull(Progression.suggest("CARDIO", "20 min", List.of()));
    }
}
