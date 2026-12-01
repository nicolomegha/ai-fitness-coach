package com.aifitness.training;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.aifitness.nutrition.BaseFoodCatalog;

/** Esercizi noti all'app ({@code training/exercises.csv}): nomi in italiano, gruppo muscolare e tipo. */
@Component
public class ExerciseCatalog {

    /** @param equipment attrezzatura minima: NONE, DUMBBELLS, KETTLEBELL, BANDS, BAR, BIKE, POOL o GYM */
    public record Exercise(String key, String name, String group, String type, String equipment) {

        /** Si può fare con l'attrezzatura indicata? Una palestra attrezzata comprende tutto tranne la piscina. */
        public boolean possibleWith(java.util.Set<String> available) {
            return switch (equipment) {
                case "NONE" -> true;
                case "POOL" -> available.contains("POOL");
                default -> available.contains(equipment) || available.contains("GYM");
            };
        }
    }

    private final Map<String, Exercise> byKey;

    public ExerciseCatalog() {
        Map<String, Exercise> map = new LinkedHashMap<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                new ClassPathResource("training/exercises.csv").getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] f = line.split(";");
                if (f.length != 5) throw new IllegalStateException("Riga non valida in exercises.csv: " + line);
                Exercise e = new Exercise(f[0].trim(), f[1].trim(), f[2].trim(), f[3].trim(), f[4].trim());
                if (map.put(e.key(), e) != null) throw new IllegalStateException("Chiave doppia: " + e.key());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        this.byKey = Map.copyOf(map);
    }

    public List<Exercise> all() {
        return byKey.values().stream().sorted(Comparator.comparing(Exercise::group).thenComparing(Exercise::name)).toList();
    }

    /** Esercizi possibili con l'attrezzatura indicata. */
    public List<Exercise> possibleWith(java.util.Set<String> equipment) {
        return all().stream().filter(e -> e.possibleWith(equipment)).toList();
    }

    public Optional<Exercise> find(String key) {
        return key == null ? Optional.empty() : Optional.ofNullable(byKey.get(key));
    }

    /** Esercizio del catalogo con lo stesso nome (senza badare a maiuscole e accenti), se esiste. */
    public Optional<Exercise> findByName(String name) {
        List<String> target = BaseFoodCatalog.words(name);
        return byKey.values().stream().filter(e -> BaseFoodCatalog.words(e.name()).equals(target)).findFirst();
    }

    /** Ogni parola cercata deve essere l'inizio di una parola del nome o del gruppo. */
    public List<Exercise> search(String query, int limit) {
        List<String> terms = BaseFoodCatalog.words(query);
        if (terms.isEmpty()) return List.of();
        List<Exercise> result = new ArrayList<>();
        for (Exercise e : all()) {
            List<String> words = BaseFoodCatalog.words(e.name() + " " + e.group());
            if (terms.stream().allMatch(t -> words.stream().anyMatch(w -> w.startsWith(t)))) result.add(e);
        }
        return result.stream().limit(limit).toList();
    }
}
