package com.aifitness.overview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.aifitness.training.PlanContent;
import com.aifitness.training.TrainingDtos.PlanResponse;
import com.aifitness.training.TrainingDtos.PlanState;

class OverviewServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 28);

    private static PlanState state(List<Integer> done) {
        PlanContent.PlanExercise ex = new PlanContent.PlanExercise("squat", "Squat", 3, "8-10", 90, null);
        PlanContent content = new PlanContent("Piano", "", List.of(
            new PlanContent.Session(1, "Full body A", "Tutto il corpo", List.of(ex)),
            new PlanContent.Session(2, "Full body B", "Tutto il corpo", List.of(ex, ex)),
            new PlanContent.Session(3, "Full body C", "Tutto il corpo", List.of(ex))), List.of());
        PlanResponse plan = new PlanResponse(UUID.randomUUID(), Instant.now(), "RULES", "rules-v1", content);
        return new PlanState(plan, LocalDate.of(2026, 11, 23), LocalDate.of(2026, 11, 29), done.size(), 3, done);
    }

    @Test
    void nextSessionIsTheFirstNotDoneThisWeek() {
        OverviewService.Week w = OverviewService.week(state(List.of(1, 3)));
        assertEquals(2, w.next().day());
        assertEquals("Full body B", w.next().name());
        assertEquals(2, w.next().exercises());
        assertEquals(3, w.planSessions());
    }

    @Test
    void noNextSessionWhenTheWeekIsCompleteOrThereIsNoPlan() {
        assertNull(OverviewService.week(state(List.of(1, 2, 3))).next());
        OverviewService.Week none = OverviewService.week(
            new PlanState(null, LocalDate.of(2026, 11, 23), LocalDate.of(2026, 11, 29), 0, 3, List.of()));
        assertNull(none.next());
        assertEquals(0, none.planSessions());
    }

    @Test
    void streakCountsConsecutiveLoggedDays() {
        Map<LocalDate, Boolean> logged = Map.of(TODAY, true, TODAY.minusDays(1), true, TODAY.minusDays(2), true,
            TODAY.minusDays(4), true);
        assertEquals(3, OverviewService.streak(logged, TODAY));
        // Oggi ancora vuoto: la serie parte da ieri e non si interrompe.
        assertEquals(2, OverviewService.streak(Map.of(TODAY.minusDays(1), true, TODAY.minusDays(2), true), TODAY));
        assertEquals(0, OverviewService.streak(Map.of(TODAY.minusDays(3), true), TODAY));
    }
}
