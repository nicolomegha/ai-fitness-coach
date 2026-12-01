package com.aifitness.nutrition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.aifitness.chat.ChatModel;
import com.aifitness.chat.DailyQuota;
import com.aifitness.nutrition.NutritionDtos.EstimateResponse;
import com.aifitness.nutrition.NutritionDtos.EstimatedItem;
import com.fasterxml.jackson.databind.ObjectMapper;

class MealEstimateServiceTest {

    private static final UUID USER = UUID.randomUUID();

    private final ChatModel model = mock(ChatModel.class);
    private final MealEstimateService service = new MealEstimateService(model, new ObjectMapper(),
        Clock.fixed(Instant.parse("2026-11-27T10:00:00Z"), ZoneOffset.UTC), 2);

    @Test
    void photoEstimateUsesTheImageAndTheNoteAndSharesTheQuota() {
        when(model.replyJsonWithImage(eq(MealEstimateService.PHOTO_PROMPT), anyString(), eq("/9j/foto"))).thenReturn("""
            {"items":[{"name":"Pizza margherita","grams":300,"kcal":800,"protein_g":30,"carbs_g":100,"fat_g":28,"fiber_g":5}]}
            """);
        var res = service.estimatePhoto(USER, "/9j/foto", "ne ho mangiata metà");
        assertEquals("Pizza margherita", res.items().get(0).name());
        org.mockito.Mockito.verify(model).replyJsonWithImage(eq(MealEstimateService.PHOTO_PROMPT),
            org.mockito.ArgumentMatchers.contains("ne ho mangiata metà"), eq("/9j/foto"));

        // Errore del modello: la quota non si consuma.
        when(model.replyJsonWithImage(anyString(), anyString(), eq("/9j/rotta"))).thenThrow(new ChatModel.UnavailableException("x", null));
        int before = res.remainingToday();
        assertThrows(ChatModel.UnavailableException.class, () -> service.estimatePhoto(USER, "/9j/rotta", null));
        when(model.replyJsonWithImage(anyString(), anyString(), eq("/9j/ok"))).thenReturn("{\"items\":[]}");
        assertEquals(before - 1, service.estimatePhoto(USER, "/9j/ok", null).remainingToday());
    }

    @Test
    void returnsItemsAndRemainingQuota() {
        when(model.replyJson(anyString(), anyString())).thenReturn("""
            {"items":[{"name":"Pasta al pomodoro","grams":250,"kcal":330,"protein_g":11,"carbs_g":62,"fat_g":5,"fiber_g":4}]}
            """);

        EstimateResponse res = service.estimate(USER, "  pasta al pomodoro ");

        assertEquals(1, res.remainingToday());
        EstimatedItem item = res.items().get(0);
        assertEquals("Pasta al pomodoro", item.name());
        assertEquals(new BigDecimal("250.0"), item.grams());
        assertEquals(new BigDecimal("330.0"), item.kcal());
        // La descrizione arriva delimitata, come dato e non come istruzione.
        verify(model).replyJson(eq(MealEstimateService.SYSTEM_PROMPT), contains("<<<\npasta al pomodoro\n>>>"));
    }

    @Test
    void recomputesInconsistentCaloriesAndDropsAbsurdValues() {
        var items = service.parse("""
            {"items":[
              {"name":"Pollo","grams":"150","kcal":2000,"protein_g":35,"carbs_g":0,"fat_g":2,"fiber_g":0},
              {"name":"Acqua","grams":-5,"kcal":-1,"protein_g":"x"},
              {"name":"","kcal":100},
              {"name":"Insalata","grams":80,"kcal":12,"protein_g":1,"carbs_g":2,"fat_g":0.2,"fiber_g":1}
            ]}
            """);

        assertEquals(3, items.size());
        assertEquals(new BigDecimal("158.0"), items.get(0).kcal()); // 35*4 + 2*9
        assertEquals(new BigDecimal("150.0"), items.get(0).grams());
        assertNull(items.get(1).grams());
        assertEquals(new BigDecimal("0.0"), items.get(1).kcal());
        assertEquals(new BigDecimal("12.0"), items.get(2).kcal()); // entro la tolleranza
    }

    @Test
    void keepsAtMostFifteenItems() {
        StringBuilder sb = new StringBuilder("{\"items\":[");
        for (int i = 0; i < 20; i++) sb.append(i == 0 ? "" : ",").append("{\"name\":\"A").append(i).append("\",\"kcal\":10}");
        assertEquals(MealEstimateService.MAX_ITEMS, service.parse(sb.append("]}").toString()).size());
    }

    @Test
    void unreadableAnswerIsUnavailableAndDoesNotConsumeQuota() {
        when(model.replyJson(anyString(), anyString())).thenReturn("non è json");
        assertThrows(ChatModel.UnavailableException.class, () -> service.estimate(USER, "una mela"));

        when(model.replyJson(anyString(), anyString())).thenReturn("{\"items\":[]}");
        assertEquals(1, service.estimate(USER, "una mela").remainingToday());
        assertTrue(service.estimate(USER, "una mela").items().isEmpty());
        assertThrows(DailyQuota.LimitReachedException.class, () -> service.estimate(USER, "una mela"));
    }
}
