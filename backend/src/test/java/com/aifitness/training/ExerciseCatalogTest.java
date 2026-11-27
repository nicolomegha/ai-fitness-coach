package com.aifitness.training;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;

class ExerciseCatalogTest {

    private final ExerciseCatalog catalog = new ExerciseCatalog();

    @Test
    void loadsExercisesWithValidTypes() {
        assertTrue(catalog.all().size() >= 50);
        assertTrue(catalog.all().stream().allMatch(e -> Set.of("STRENGTH", "BODYWEIGHT", "CARDIO").contains(e.type())));
    }

    @Test
    void searchesByNameAndMuscleGroup() {
        assertTrue(catalog.search("panca", 10).stream().allMatch(e -> e.name().startsWith("Panca")));
        assertTrue(catalog.search("schiena", 20).stream().anyMatch(e -> e.key().equals("lat-pulldown")));
        assertTrue(catalog.search("xyz", 10).isEmpty());
    }

    @Test
    void findsByNameIgnoringCaseAndAccents() {
        assertEquals("pull-up", catalog.findByName("trazioni alla SBARRA").orElseThrow().key());
        assertTrue(catalog.findByName("Trazioni").isEmpty());
    }
}
