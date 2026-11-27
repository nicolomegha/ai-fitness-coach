package com.aifitness.nutrition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class BaseFoodCatalogTest {

    private final BaseFoodCatalog catalog = new BaseFoodCatalog();

    @Test
    void loadsAllFoodsWithPlausibleValues() {
        assertTrue(catalog.size() >= 90, "alimenti: " + catalog.size());
        // Le parole di ricerca hanno almeno 2 lettere: una sola lettera non trova nulla.
        assertTrue(catalog.search("a", 10).isEmpty());
    }

    @Test
    void energyIsConsistentWithMacros() {
        // Ogni riga: kcal vicine a 4*proteine + 4*carboidrati + 9*grassi + 2*fibra (alcol escluso).
        for (String q : List.of("pasta", "riso", "pollo", "yogurt", "mela", "olio", "mandorle", "lenticchie")) {
            for (FoodItem f : catalog.search(q, 20)) {
                var n = f.per100g();
                double computed = 4 * n.proteinG() + 4 * n.carbsG() + 9 * n.fatG() + 2 * n.fiberG();
                assertTrue(Math.abs(computed - n.kcal()) <= Math.max(25, 0.12 * n.kcal()),
                    f.name() + ": " + n.kcal() + " kcal dichiarate, " + Math.round(computed) + " dai macro");
            }
        }
    }

    @Test
    void everyWordMustMatchTheStartOfAWord() {
        assertEquals("Petto di pollo", catalog.search("pet pol", 5).get(0).name());
        assertTrue(catalog.search("pollo", 10).stream().anyMatch(f -> f.name().equals("Cosce di pollo (senza pelle)")));
        assertTrue(catalog.search("ollo", 10).isEmpty());
    }

    @Test
    void ignoresCaseAndAccents() {
        assertEquals("Caffè espresso", catalog.search("CAFFE", 5).get(0).name());
    }

    @Test
    void namesStartingWithTheQueryComeFirst() {
        List<FoodItem> results = catalog.search("riso", 10);
        assertTrue(results.get(0).name().startsWith("Riso"));
        assertTrue(results.stream().anyMatch(f -> f.name().startsWith("Gallette di riso")));
        assertTrue(results.indexOf(results.stream().filter(f -> f.name().startsWith("Gallette")).findFirst().get())
            > results.indexOf(results.stream().filter(f -> f.name().startsWith("Riso")).findFirst().get()));
    }

    @Test
    void itemsCarrySourceAndServing() {
        FoodItem apple = catalog.search("mela", 1).get(0);
        assertEquals("BASE", apple.source());
        assertEquals(150.0, apple.servingGrams());
        assertEquals(false, apple.needsDetails());
    }
}
