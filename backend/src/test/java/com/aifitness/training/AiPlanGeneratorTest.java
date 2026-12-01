package com.aifitness.training;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.aifitness.chat.ChatModel;
import com.fasterxml.jackson.databind.ObjectMapper;

class AiPlanGeneratorTest {

    private final ChatModel model = mock(ChatModel.class);
    private final AiPlanGenerator generator = new AiPlanGenerator(model, new ExerciseCatalog(), new ObjectMapper());

    private static final String TWO_SESSIONS = """
        {"title":"Piano forza","summary":"Due sessioni.","tips":["Riscaldati","Dormi bene"],
         "sessions":[
           {"name":"A","focus":"Gambe","exercises":[
             {"key":"squat","name":"Squat","sets":12,"reps":"5","rest_sec":9999},
             {"key":"inventato","name":"Trazioni alla sbarra","sets":3,"reps":"6-8","rest_sec":120},
             {"key":"boh","name":"Esercizio misterioso","sets":3,"reps":"10"},
             {"key":"plank","name":"Plank","sets":3,"reps":""}]},
           {"name":"B","exercises":[
             {"key":"bench-press","sets":3,"reps":"8-10","rest_sec":90,"notes":"Scapole addotte"},
             {"key":"barbell-row","sets":3,"reps":"8-10","rest_sec":90}]}
         ]}
        """;

    @Test
    void parsesAndCleansThePlan() {
        when(model.replyJson(eq(AiPlanGenerator.SYSTEM_PROMPT), anyString(), eq(AiPlanGenerator.MAX_TOKENS))).thenReturn(TWO_SESSIONS);

        PlanContent plan = generator.generate(new AiPlanGenerator.Input(2, "MUSCLE_GAIN", "INTERMEDIATE", 30, "MALE", List.of()));

        assertEquals("Piano forza", plan.title());
        assertEquals(2, plan.sessions().size());
        var a = plan.sessions().get(0);
        assertEquals(1, a.day());
        // L'esercizio sconosciuto viene scartato; quello con chiave sbagliata ritrovato per nome.
        assertEquals(List.of("squat", "pull-up", "plank"), a.exercises().stream().map(PlanContent.PlanExercise::exerciseKey).toList());
        assertEquals("Squat con bilanciere", a.exercises().get(0).name());
        assertEquals(8, a.exercises().get(0).sets());
        assertEquals(600, a.exercises().get(0).restSec());
        assertEquals("30 s", a.exercises().get(2).reps()); // a tempo senza durata indicata
        assertEquals("", plan.sessions().get(1).focus());
        assertEquals("Scapole addotte", plan.sessions().get(1).exercises().get(0).notes());
        assertNull(plan.sessions().get(1).exercises().get(1).notes());
        assertEquals(2, plan.tips().size());
    }

    @Test
    void wrongNumberOfSessionsIsRejected() {
        when(model.replyJson(anyString(), anyString(), eq(AiPlanGenerator.MAX_TOKENS))).thenReturn(TWO_SESSIONS);
        assertThrows(ChatModel.UnavailableException.class,
            () -> generator.generate(new AiPlanGenerator.Input(3, "MAINTENANCE", "BEGINNER", 40, "FEMALE", List.of())));
    }

    @Test
    void invalidJsonOrEmptySessionsAreRejected() {
        var one = new AiPlanGenerator.Input(1, "MAINTENANCE", "BEGINNER", 40, "FEMALE", List.of());
        assertThrows(ChatModel.UnavailableException.class, () -> generator.parse("non json", one));
        assertThrows(ChatModel.UnavailableException.class, () -> generator.parse("""
            {"sessions":[{"name":"A","exercises":[{"key":"boh"}]}]}
            """, one));
    }

    private static AiPlanGenerator.Input mixed(java.util.Set<String> equipment) {
        return new AiPlanGenerator.Input("MAINTENANCE", "INTERMEDIATE", 35, "FEMALE", List.of(),
            List.of(new TrainingPreferencesService.Activity("RUNNING", 1), new TrainingPreferencesService.Activity("OTHER", 1)),
            "boxe", equipment, 45);
    }

    @Test
    void combinedTypesAreCheckedAndOtherSessionsMayDescribeTheActivity() {
        String raw = """
            {"title":"Corsa e boxe","sessions":[
              {"type":"RUNNING","name":"Corsa facile","exercises":[
                {"key":"warm-up","sets":1,"reps":"5 min"},{"key":"running","sets":1,"reps":"30 min","notes":"ritmo facile"},
                {"key":"bench-press","sets":3,"reps":"8"}]},
              {"type":"OTHER","name":"Boxe","exercises":[
                {"key":"","name":"Sacco: 6 riprese da 2 minuti","sets":6,"reps":"2 min","rest_sec":60},
                {"key":"cool-down","sets":1,"reps":"5 min"}]}
            ]}""";
        PlanContent plan = generator.parse(raw, mixed(java.util.Set.of()));
        assertEquals(List.of("RUNNING", "OTHER"), plan.sessions().stream().map(PlanContent.Session::type).toList());
        assertEquals(45, plan.sessions().get(0).minutes());
        // La panca richiede la palestra: scartata. La voce libera è ammessa solo nella sessione OTHER.
        assertEquals(List.of("warm-up", "running"),
            plan.sessions().get(0).exercises().stream().map(PlanContent.PlanExercise::exerciseKey).toList());
        assertNull(plan.sessions().get(1).exercises().get(0).exerciseKey());
        assertEquals("Sacco: 6 riprese da 2 minuti", plan.sessions().get(1).exercises().get(0).name());

        // Sessioni per tipo diverse da quelle richieste: risposta rifiutata (si usa il piano a regole).
        String wrong = raw.replace("\"type\":\"OTHER\"", "\"type\":\"RUNNING\"");
        assertThrows(ChatModel.UnavailableException.class, () -> generator.parse(wrong, mixed(java.util.Set.of())));
    }

    @Test
    void promptListsTheChoicesAndOnlyPossibleExercises() {
        String prompt = generator.prompt(mixed(java.util.Set.of("DUMBBELLS")));
        assertTrue(prompt.contains("RUNNING (Corsa): 1"));
        assertTrue(prompt.contains("OTHER (Altro: boxe): 1"));
        assertTrue(prompt.contains("Durata di ogni sessione: 45 minuti"));
        assertTrue(prompt.contains("Attrezzatura disponibile: manubri"));
        assertTrue(prompt.contains("\ngoblet-squat |"));
        assertFalse(prompt.contains("\nbench-press |"), "serve la palestra");
        assertFalse(prompt.contains("\nswimming |"), "serve la piscina");
    }

    @Test
    void promptContainsProfileHistoryAndCatalogOnly() {
        String prompt = generator.prompt(new AiPlanGenerator.Input(3, "WEIGHT_LOSS", "BEGINNER", 35, "FEMALE",
            List.of("4 allenamenti", "Squat con bilanciere: migliore 60 kg x 8")));

        assertTrue(prompt.contains("Sessioni a settimana: 3"));
        assertTrue(prompt.contains("perdere peso"));
        assertTrue(prompt.contains("principiante"));
        assertTrue(prompt.contains("Sesso: donna"));
        assertTrue(prompt.contains("- Squat con bilanciere: migliore 60 kg x 8"));
        assertTrue(prompt.contains("lat-pulldown | Lat machine | Schiena | con carico"));
        assertFalse(prompt.contains("@"));
    }
}
