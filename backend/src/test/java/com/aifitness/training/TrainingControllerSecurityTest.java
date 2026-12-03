package com.aifitness.training;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.aifitness.chat.ChatModel;
import com.aifitness.chat.DailyQuota;
import com.aifitness.security.SecurityConfig;

@WebMvcTest(TrainingController.class)
@Import({SecurityConfig.class, ExerciseCatalog.class})
class TrainingControllerSecurityTest {

    private static final UUID USER_ID = UUID.fromString("9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d");

    @Autowired private MockMvc mockMvc;
    @MockitoBean private JwtDecoder jwtDecoder;
    @MockitoBean private TrainingService service;
    @MockitoBean private PlanService plans;
    @MockitoBean private TrainingPreferencesService preferences;
    @MockitoBean private SessionPrepService prep;
    @MockitoBean private PlanImportService imports;

    private static RequestPostProcessor user() {
        return jwt().jwt(t -> t.subject(USER_ID.toString()));
    }

    private static final String VALID = """
        {"performedOn":"2026-11-27","title":"Gambe","durationMin":60,"perceivedEffort":7,
         "sets":[{"exerciseKey":"squat","exerciseName":"Squat","reps":8,"weightKg":60}]}
        """;

    @Test
    void everyEndpointRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/training/exercises")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/training/workouts")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/training/plan")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/training/plan")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/training/workouts").contentType(MediaType.APPLICATION_JSON).content(VALID))
            .andExpect(status().isUnauthorized());
        verifyNoInteractions(service, plans);
    }

    @Test
    void catalogSearch() throws Exception {
        mockMvc.perform(get("/api/v1/training/exercises?q=lat machine").with(user()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].key").value("lat-pulldown"))
            .andExpect(jsonPath("$[0].group").value("Schiena"));
    }

    @Test
    void workoutValidation() throws Exception {
        String[] invalid = {
            VALID.replace("\"title\":\"Gambe\"", "\"title\":\"\""),
            VALID.replace("\"perceivedEffort\":7", "\"perceivedEffort\":11"),
            VALID.replace("\"durationMin\":60", "\"durationMin\":0"),
            VALID.replace("\"reps\":8,", ""), // serie senza ripetizioni, tempo o distanza
            VALID.replace("\"weightKg\":60", "\"weightKg\":60.25"),
            VALID.replace("[{\"exerciseKey\":\"squat\",\"exerciseName\":\"Squat\",\"reps\":8,\"weightKg\":60}]", "[]"),
            VALID.replace("\"performedOn\":\"2026-11-27\",", ""),
        };
        for (String body : invalid) {
            mockMvc.perform(post("/api/v1/training/workouts").with(user()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test
    void domainErrorsHaveReadableCodes() throws Exception {
        var create = post("/api/v1/training/workouts").with(user()).contentType(MediaType.APPLICATION_JSON).content(VALID);

        doThrow(new TrainingService.FutureDateException()).when(service).create(eq(USER_ID), any());
        mockMvc.perform(create).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("FUTURE_DATE"));

        doThrow(new TrainingService.InvalidPlanException()).when(service).create(eq(USER_ID), any());
        mockMvc.perform(create).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("INVALID_PLAN"));

        doThrow(new TrainingService.UnknownExerciseException("x")).when(service).create(eq(USER_ID), any());
        mockMvc.perform(create).andExpect(status().isNotFound()).andExpect(jsonPath("$.error").value("UNKNOWN_EXERCISE"));
    }

    @Test
    void planErrorsHaveReadableCodes() throws Exception {
        var generate = post("/api/v1/training/plan").with(user());

        doThrow(new PlanService.ProfileRequiredException()).when(plans).generate(USER_ID);
        mockMvc.perform(generate).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("PROFILE_REQUIRED"));

        doThrow(new PlanService.NoTrainingDaysException()).when(plans).generate(USER_ID);
        mockMvc.perform(generate).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("NO_TRAINING_DAYS"));

        doThrow(new DailyQuota.LimitReachedException(600)).when(plans).generate(USER_ID);
        mockMvc.perform(generate).andExpect(status().isTooManyRequests())
            .andExpect(header().string("Retry-After", "600"))
            .andExpect(jsonPath("$.error").value("PLAN_DAILY_LIMIT"));

        doThrow(new ChatModel.UnavailableException("x", null)).when(plans).generate(USER_ID);
        mockMvc.perform(generate).andExpect(status().isBadGateway()).andExpect(jsonPath("$.error").value("AI_UNAVAILABLE"));
    }

    @Test
    void queryParametersAreChecked() throws Exception {
        when(service.today()).thenReturn(LocalDate.of(2026, 11, 27));
        mockMvc.perform(get("/api/v1/training/workouts?from=2026-11-27&to=2026-11-01").with(user())).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/training/workouts?from=2024-01-01&to=2026-11-01").with(user())).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/training/summary?weeks=0").with(user())).andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/training/summary?weeks=53").with(user())).andExpect(status().isBadRequest());
    }
    @Test
    void importNeedsAPhotoOrTextAndHasReadableErrors() throws Exception {
        var read = post("/api/v1/training/plan/import/read").with(user()).contentType(MediaType.APPLICATION_JSON);
        mockMvc.perform(post("/api/v1/training/plan/import/read").contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"Panca 4x10\"}"))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(read.content("{}")).andExpect(status().isBadRequest());
        mockMvc.perform(read.content("{\"text\":\"corto\"}")).andExpect(status().isBadRequest());
        mockMvc.perform(read.content("{\"image\":\"data:image/png;base64,AAAA\"}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("INVALID_IMAGE"));
        verifyNoInteractions(imports);

        String text = "{\"text\":\"Giorno A: panca piana 4x10\"}";
        doThrow(new PlanImportService.EmptyImportException()).when(imports).read(USER_ID, null, "Giorno A: panca piana 4x10");
        mockMvc.perform(read.content(text)).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error").value("PLAN_IMPORT_EMPTY"));
        doThrow(new PlanImportService.ImportLimitException(300)).when(imports).read(USER_ID, null, "Giorno A: panca piana 4x10");
        mockMvc.perform(read.content(text)).andExpect(status().isTooManyRequests())
            .andExpect(header().string("Retry-After", "300")).andExpect(jsonPath("$.error").value("IMPORT_DAILY_LIMIT"));
        doThrow(new ChatModel.ConsentRequiredException()).when(imports).read(USER_ID, null, "Giorno A: panca piana 4x10");
        mockMvc.perform(read.content(text)).andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("AI_CONSENT_REQUIRED"));
        doThrow(new ChatModel.NotConfiguredException()).when(imports).read(USER_ID, null, "Giorno A: panca piana 4x10");
        mockMvc.perform(read.content(text)).andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.error").value("AI_NOT_CONFIGURED"));
    }

    @Test
    void savingAnImportedPlanReturnsTheNewState() throws Exception {
        String body = """
            {"title":"Scheda","sessions":[{"day":1,"name":"A","exercises":[{"exerciseKey":"squat","name":"Squat","sets":4,"reps":"10","restSec":90}]}]}
            """;
        mockMvc.perform(post("/api/v1/training/plan/import").with(user()).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated());
        org.mockito.Mockito.verify(imports).save(eq(USER_ID), any(PlanContent.class));

        doThrow(new PlanImportService.EmptyImportException()).when(imports).save(eq(USER_ID), any(PlanContent.class));
        mockMvc.perform(post("/api/v1/training/plan/import").with(user()).contentType(MediaType.APPLICATION_JSON).content("{\"sessions\":[]}"))
            .andExpect(status().isUnprocessableEntity());
    }
}
