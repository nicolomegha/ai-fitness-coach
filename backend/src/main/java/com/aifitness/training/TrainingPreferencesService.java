package com.aifitness.training;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.fitness.FitnessProfile;
import com.aifitness.fitness.FitnessProfileRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Lettura, validazione e salvataggio delle preferenze di allenamento. */
@Service
public class TrainingPreferencesService {

    private final TrainingPreferencesRepository repo;
    private final FitnessProfileRepository profiles;
    private final ObjectMapper json;
    private final Clock clock;

    public TrainingPreferencesService(TrainingPreferencesRepository repo, FitnessProfileRepository profiles,
                                      ObjectMapper json, Clock clock) {
        this.repo = repo;
        this.profiles = profiles;
        this.json = json;
        this.clock = clock;
    }

    /** Un tipo di allenamento con i giorni a settimana dedicati. */
    public record Activity(String type, int days) {}

    /**
     * @param saved {@code false} se l'utente non ha ancora scelto: valori predefiniti (palestra, come prima di questa
     *              funzione, con i giorni del profilo)
     */
    public record Preferences(List<Activity> activities, String otherActivity, List<String> equipment,
                              int sessionMinutes, boolean saved) {

        public int totalDays() {
            return activities.stream().mapToInt(Activity::days).sum();
        }

        public Set<String> equipmentSet() {
            return new HashSet<>(equipment);
        }
    }

    @Transactional(readOnly = true)
    public Preferences get(UUID userId) {
        return repo.findById(userId).map(this::toPreferences).orElseGet(() -> defaults(userId));
    }

    /** Salva le preferenze; la somma dei giorni diventa i giorni di allenamento del profilo. */
    @Transactional
    public Preferences save(UUID userId, Preferences in) {
        Preferences clean = validate(in);
        TrainingPreferences entity = repo.findById(userId).orElseGet(() -> new TrainingPreferences(userId));
        try {
            entity.update(json.writeValueAsString(clean.activities()), clean.otherActivity(),
                String.join(",", clean.equipment()), clean.sessionMinutes(), clock.instant());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        repo.save(entity);
        profiles.findByUser_Id(userId).ifPresent(p -> p.setTrainingDaysPerWeek(clean.totalDays()));
        return clean;
    }

    /** Controlla e ripulisce le scelte; lancia {@link InvalidPreferencesException} con il motivo. */
    static Preferences validate(Preferences in) {
        if (in == null || in.activities() == null || in.activities().isEmpty()) throw new InvalidPreferencesException("NO_ACTIVITIES");
        Set<String> equipment = new LinkedHashSet<>();
        for (String e : in.equipment() == null ? List.<String>of() : in.equipment()) {
            if (!TrainingActivity.EQUIPMENT.contains(e)) throw new InvalidPreferencesException("UNKNOWN_EQUIPMENT");
            equipment.add(e);
        }
        if (!TrainingActivity.SESSION_MINUTES.contains(in.sessionMinutes())) throw new InvalidPreferencesException("INVALID_DURATION");

        List<Activity> activities = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Activity a : in.activities()) {
            TrainingActivity type = TrainingActivity.of(a.type()).orElseThrow(() -> new InvalidPreferencesException("UNKNOWN_ACTIVITY"));
            if (!seen.add(type.name())) throw new InvalidPreferencesException("DUPLICATE_ACTIVITY");
            if (a.days() < 1 || a.days() > 7) throw new InvalidPreferencesException("INVALID_DAYS");
            if (!type.possibleWith(equipment)) throw new InvalidPreferencesException("MISSING_EQUIPMENT_" + type.name());
            activities.add(new Activity(type.name(), a.days()));
        }
        int total = activities.stream().mapToInt(Activity::days).sum();
        if (total > 7) throw new InvalidPreferencesException("TOO_MANY_DAYS");

        String other = null;
        if (seen.contains("OTHER")) {
            other = in.otherActivity() == null ? "" : in.otherActivity().replaceAll("[\\p{Cntrl}<>]", "").trim();
            if (other.isEmpty()) throw new InvalidPreferencesException("OTHER_ACTIVITY_REQUIRED");
            if (other.length() > 60) other = other.substring(0, 60).trim();
        }
        return new Preferences(List.copyOf(activities), other, List.copyOf(equipment), in.sessionMinutes(), true);
    }

    private Preferences toPreferences(TrainingPreferences p) {
        try {
            List<Activity> activities = json.readValue(p.getActivities(), new TypeReference<List<Activity>>() {});
            List<String> equipment = p.getEquipment().isBlank() ? List.of() : Arrays.asList(p.getEquipment().split(","));
            return new Preferences(activities, p.getOtherActivity(), equipment, p.getSessionMinutes(), true);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Corrupted training preferences", e);
        }
    }

    private Preferences defaults(UUID userId) {
        int days = profiles.findByUser_Id(userId).map(FitnessProfile::getTrainingDaysPerWeek).filter(d -> d != null && d > 0).orElse(3);
        return new Preferences(List.of(new Activity("GYM", Math.min(7, days))), null, List.of("GYM"), 60, false);
    }

    public static class InvalidPreferencesException extends RuntimeException {
        private final String reason;

        public InvalidPreferencesException(String reason) {
            super("Invalid training preferences: " + reason);
            this.reason = reason;
        }

        public String reason() {
            return reason;
        }
    }
}
