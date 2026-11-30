package com.aifitness.nutrition;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Alimenti di base (pasta, riso, carne, frutta...) con valori medi per 100 g, letti da
 * {@code nutrition/base-foods.csv}. Coprono quello che Open Food Facts, fatto soprattutto di
 * prodotti confezionati, trova male. Ricerca locale: nessuna chiamata esterna.
 */
@Component
public class BaseFoodCatalog {

    private record Entry(FoodItem item, List<String> words, Set<String> tags) {}

    private final List<Entry> entries;
    private final Map<String, Entry> byName;

    public BaseFoodCatalog() {
        this(new ClassPathResource("nutrition/base-foods.csv"));
    }

    BaseFoodCatalog(ClassPathResource resource) {
        List<Entry> list = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] f = line.split(";", -1);
                if (f.length != 8) throw new IllegalStateException("Riga non valida in base-foods.csv: " + line);
                FoodItem item = new FoodItem("BASE", null, f[0].trim(), null, Double.valueOf(f[6]),
                    new FoodItem.Per100g(Double.parseDouble(f[1]), Double.parseDouble(f[2]),
                        Double.parseDouble(f[3]), Double.parseDouble(f[4]), Double.valueOf(f[5])),
                    false);
                Set<String> tags = f[7].isBlank() ? Set.of() : Set.of(f[7].trim().split("\\|"));
                list.add(new Entry(item, words(item.name()), tags));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        this.entries = List.copyOf(list);
        Map<String, Entry> map = new HashMap<>();
        for (Entry e : entries) map.put(String.join(" ", e.words()), e);
        this.byName = Map.copyOf(map);
    }

    public int size() {
        return entries.size();
    }

    /** Tutti gli alimenti, nell'ordine del file. */
    public List<FoodItem> all() {
        return entries.stream().map(Entry::item).toList();
    }

    /** Alimento con questo nome, senza badare a maiuscole, accenti e punteggiatura. */
    public Optional<FoodItem> find(String name) {
        return Optional.ofNullable(byName.get(String.join(" ", words(name)))).map(Entry::item);
    }

    /** Etichette dell'alimento (MEAT, DAIRY, GLUTEN...); vuote se non esiste. */
    public Set<String> tagsOf(String name) {
        Entry e = byName.get(String.join(" ", words(name)));
        return e == null ? Set.of() : e.tags();
    }

    /**
     * Ogni parola cercata deve essere l'inizio di una parola del nome ("pet pol" trova
     * "Petto di pollo"). Prima i nomi che iniziano con la ricerca, poi in ordine alfabetico.
     */
    public List<FoodItem> search(String query, int limit) {
        List<String> terms = words(query);
        if (terms.isEmpty()) return List.of();
        String first = terms.get(0);
        return entries.stream()
            .filter(e -> terms.stream().allMatch(t -> e.words().stream().anyMatch(w -> w.startsWith(t))))
            .sorted(Comparator.<Entry, Boolean>comparing(e -> !e.words().get(0).startsWith(first))
                .thenComparing(e -> e.item().name()))
            .limit(limit)
            .map(Entry::item)
            .toList();
    }

    /** Minuscole, senza accenti né punteggiatura, parole di almeno 2 lettere (salta "d'", "e"...). */
    public static List<String> words(String text) {
        String plain = Normalizer.normalize(text, Normalizer.Form.NFD)
            .replaceAll("\\p{M}", "")
            .toLowerCase(Locale.ITALIAN)
            .replaceAll("[^a-z0-9]+", " ");
        return Arrays.stream(plain.trim().split(" "))
            .filter(w -> w.length() >= 2)
            .toList();
    }
}
