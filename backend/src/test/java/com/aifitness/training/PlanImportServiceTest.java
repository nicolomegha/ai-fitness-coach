package com.aifitness.training;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.aifitness.chat.ChatModel;
import com.aifitness.training.PlanContent.PlanExercise;
import com.aifitness.training.PlanContent.Session;
import com.fasterxml.jackson.databind.ObjectMapper;

class PlanImportServiceTest {

    private static final UUID USER = UUID.randomUUID();

    private final ChatModel model = mock(ChatModel.class);
    private final TrainingPlanRepository plans = mock(TrainingPlanRepository.class);
    private final ObjectMapper json = new ObjectMapper();
    private final PlanImportService service = new PlanImportService(model, new ExerciseCatalog(), plans, json,
        Clock.fixed(Instant.parse("2026-12-03T10:00:00Z"), ZoneOffset.UTC), 2);

    private static final String CARD = """
        {"title":"Scheda ipertrofia","summary":"8 settimane","tips":["Aumenta il carico quando chiudi tutte le serie"],
         "sessions":[
           {"name":"Giorno A","focus":"Petto","exercises":[
             {"key":"bench-press","name":"Panca","sets":4,"reps":"8-10","rest_sec":90},
             {"key":"","name":"Croci ai cavi alti","sets":3,"reps":"12/10/8","rest_sec":60,"notes":"superserie con il successivo"},
             {"key":"inventata","name":"Squat con bilanciere","sets":20,"reps":"10","rest_sec":5000},
             {"key":"","name":"","sets":3,"reps":"10"}]},
           {"name":"","exercises":[]},
           {"name":"","exercises":[{"key":"plank","sets":3,"reps":"30 s"}]}
         ]}
        """;

    @Test
    void readsACardFromTextAndCleansIt() {
        when(model.replyJson(eq(PlanImportService.SYSTEM_PROMPT), contains("panca 4x8-10"), eq(PlanImportService.MAX_TOKENS))).thenReturn(CARD);

        var result = service.read(USER, null, "Giorno A: panca 4x8-10 rec 90''");

        PlanContent plan = result.draft();
        assertEquals(1, result.remainingToday());
        assertEquals("Scheda ipertrofia", plan.title());
        // La sessione vuota sparisce, le altre sono numerate di seguito.
        assertEquals(2, plan.sessions().size());
        Session a = plan.sessions().get(0);
        assertEquals(1, a.day());
        assertEquals("GYM", a.type());
        assertEquals(List.of("Panca piana con bilanciere", "Croci ai cavi alti", "Squat con bilanciere"),
            a.exercises().stream().map(PlanExercise::name).toList());
        // Riconosciuti nel catalogo per chiave o per nome; quello che non c'è resta con il nome della scheda.
        assertEquals("bench-press", a.exercises().get(0).exerciseKey());
        assertNull(a.exercises().get(1).exerciseKey());
        assertEquals("squat", a.exercises().get(2).exerciseKey());
        assertEquals("12/10/8", a.exercises().get(1).reps());
        assertEquals("superserie con il successivo", a.exercises().get(1).notes());
        assertEquals(10, a.exercises().get(2).sets());
        assertEquals(600, a.exercises().get(2).restSec());
        Session b = plan.sessions().get(1);
        assertEquals(2, b.day());
        assertEquals("Giorno B", b.name());
        assertEquals("Plank", b.exercises().get(0).name());
        verify(plans, never()).save(any());
    }

    @Test
    void readsFromAPhotoWithTheVisionModel() {
        when(model.replyJsonWithImage(eq(PlanImportService.SYSTEM_PROMPT), contains("Nota dell'utente"), eq("abc"),
            eq(PlanImportService.MAX_TOKENS))).thenReturn(CARD);
        assertEquals(2, service.read(USER, "abc", "la seconda pagina è il giorno B").draft().sessions().size());
    }

    @Test
    void noCardFoundCountsTowardsTheLimitButErrorsDoNot() {
        when(model.replyJson(anyString(), anyString(), eq(PlanImportService.MAX_TOKENS)))
            .thenThrow(new ChatModel.UnavailableException("x", null))
            .thenReturn("non json")
            .thenReturn("{\"sessions\":[]}");
        assertThrows(ChatModel.UnavailableException.class, () -> service.read(USER, null, "Panca piana 4x10"));
        assertThrows(ChatModel.UnavailableException.class, () -> service.read(USER, null, "Panca piana 4x10"));
        assertThrows(PlanImportService.EmptyImportException.class, () -> service.read(USER, null, "La mia lista della spesa"));

        when(model.replyJson(anyString(), anyString(), eq(PlanImportService.MAX_TOKENS))).thenReturn(CARD);
        service.read(USER, null, "Panca piana 4x10");
        assertThrows(PlanImportService.ImportLimitException.class, () -> service.read(USER, null, "Panca piana 4x10"));
    }

    @Test
    void savesTheCheckedPlanAsTheActiveOneWithoutAi() throws Exception {
        var draft = new PlanContent("  ", null, List.of(
            new Session(5, "Push", "Petto <b>spalle</b>", List.of(
                new PlanExercise("non-esiste", "Panca inclinata manubri", 0, "", -10, " "),
                new PlanExercise("squat", " ", 4, "10", 90, null)), "INVENTATO", 500)),
            null);

        service.save(USER, draft);

        ArgumentCaptor<TrainingPlan> saved = ArgumentCaptor.forClass(TrainingPlan.class);
        verify(plans).save(saved.capture());
        assertEquals("IMPORT", saved.getValue().getSource());
        PlanContent content = json.readValue(saved.getValue().getContent(), PlanContent.class);
        assertEquals("La mia scheda", content.title());
        Session s = content.sessions().get(0);
        assertEquals(1, s.day());
        assertEquals("GYM", s.type());
        assertEquals(240, s.minutes());
        assertTrue(!s.focus().contains("<"));
        PlanExercise first = s.exercises().get(0);
        assertNull(first.exerciseKey());
        assertEquals(1, first.sets());
        assertEquals("—", first.reps());
        assertEquals(0, first.restSec());
        assertNull(first.notes());
        // Nome vuoto con chiave del catalogo: prende il nome del catalogo.
        assertEquals("Squat con bilanciere", s.exercises().get(1).name());
        verify(model, never()).replyJson(anyString(), anyString(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void aPlanWithoutExercisesIsNotSaved() {
        var empty = new PlanContent("Vuota", "", List.of(new Session(1, "A", "", List.of())), List.of());
        assertThrows(PlanImportService.EmptyImportException.class, () -> service.save(USER, empty));
        verify(plans, never()).save(any());
    }
}
