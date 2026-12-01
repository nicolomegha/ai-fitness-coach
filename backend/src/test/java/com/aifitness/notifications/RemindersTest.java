package com.aifitness.notifications;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.aifitness.measurements.BodyMeasurement;
import com.aifitness.measurements.BodyMeasurementRepository;
import com.aifitness.nutrition.FoodEntry;
import com.aifitness.nutrition.FoodEntryRepository;
import com.aifitness.privacy.ConsentService;
import com.aifitness.training.WorkoutRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

class RemindersTest {

    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000009");
    // Lunedì 30 novembre 2026, 20:00 UTC = 21:00 a Roma.
    private static final Instant MONDAY_21_ROME = Instant.parse("2026-11-30T20:00:00Z");

    private final ReminderSettingsRepository settings = mock(ReminderSettingsRepository.class);
    private final PushSubscriptionRepository subs = mock(PushSubscriptionRepository.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final PushSender sender = mock(PushSender.class);
    private final FoodEntryRepository food = mock(FoodEntryRepository.class);
    private final WorkoutRepository workouts = mock(WorkoutRepository.class);
    private final BodyMeasurementRepository measurements = mock(BodyMeasurementRepository.class);
    private final ConsentService consents = mock(ConsentService.class);
    private final ReminderScheduler scheduler = new ReminderScheduler(settings, subs, notifications, sender, food, workouts,
        measurements, consents, new TransactionTemplate(mock(PlatformTransactionManager.class)), Clock.systemUTC());

    private ReminderSettings s;

    @BeforeEach
    void setUp() {
        s = new ReminderSettings(USER);
        s.timezone = "Europe/Rome";
        s.diaryEnabled = true;
        s.diaryTime = LocalTime.of(21, 0);
        s.workoutEnabled = true;
        s.workoutDays = "1,3,5";
        s.workoutTime = LocalTime.of(21, 0);
        s.weighEnabled = true;
        s.weighDay = 1;
        s.weighTime = LocalTime.of(21, 0);
        when(consents.hasHealthDataConsent(USER)).thenReturn(true);
        when(subs.findByUserId(USER)).thenReturn(List.of(new PushSubscription(USER, "https://fcm.googleapis.com/x", "k", "a", Instant.EPOCH)));
        when(settings.claimDiary(any(), any())).thenReturn(1);
        when(settings.claimWorkout(any(), any())).thenReturn(1);
        when(settings.claimWeigh(any(), any())).thenReturn(1);
        when(food.findByUserIdAndEatenOnOrderByCreatedAtAsc(any(), any())).thenReturn(List.of());
        when(workouts.findWithSets(any(), any(), any())).thenReturn(List.of());
        when(measurements.findFirstByUserIdAndWeightKgIsNotNullOrderByMeasuredAtDesc(USER)).thenReturn(Optional.empty());
    }

    @Test
    void dueRemindersAreSentInTheUsersTimezoneOnlyWhenNeeded() {
        scheduler.check(s, MONDAY_21_ROME);
        verify(notifications).sendToUser(anyList(), eq("Diario alimentare"), anyString(), eq("/?view=nutrition"), eq("diary"));
        verify(notifications).sendToUser(anyList(), eq("Allenamento"), anyString(), eq("/?view=training"), eq("workout"));
        verify(notifications).sendToUser(anyList(), eq("Pesata settimanale"), anyString(), eq("/?view=progress"), eq("weigh"));
        verify(settings).claimDiary(USER, LocalDate.of(2026, 11, 30));
    }

    @Test
    void nothingIsSentWhenAlreadyDoneOrNotTheRightTime() {
        when(food.findByUserIdAndEatenOnOrderByCreatedAtAsc(any(), any())).thenReturn(List.of(mock(FoodEntry.class)));
        when(workouts.findWithSets(any(), any(), any())).thenReturn(List.of(mock(com.aifitness.training.Workout.class)));
        BodyMeasurement recent = mock(BodyMeasurement.class);
        when(recent.getMeasuredAt()).thenReturn(MONDAY_21_ROME.minusSeconds(3 * 86400));
        when(measurements.findFirstByUserIdAndWeightKgIsNotNullOrderByMeasuredAtDesc(USER)).thenReturn(Optional.of(recent));
        scheduler.check(s, MONDAY_21_ROME);
        verify(notifications, never()).sendToUser(anyList(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void wrongMinuteDayConsentOrDuplicateSendNothing() {
        scheduler.check(s, MONDAY_21_ROME.plusSeconds(60)); // 21:01
        scheduler.check(s, MONDAY_21_ROME.plusSeconds(86400)); // martedì: niente allenamento né pesata...
        verify(notifications, never()).sendToUser(anyList(), eq("Allenamento"), anyString(), anyString(), anyString());
        verify(notifications, never()).sendToUser(anyList(), eq("Pesata settimanale"), anyString(), anyString(), anyString());

        when(consents.hasHealthDataConsent(USER)).thenReturn(false);
        when(settings.claimDiary(any(), any())).thenReturn(0);
        scheduler.check(s, MONDAY_21_ROME.plusSeconds(2 * 86400));
        when(consents.hasHealthDataConsent(USER)).thenReturn(true);
        scheduler.check(s, MONDAY_21_ROME.plusSeconds(3 * 86400)); // già inviato (claim = 0)
        // ...ma il diario di martedì sì (una sola volta in tutto il test oltre a nessun altro).
        verify(notifications, org.mockito.Mockito.times(1)).sendToUser(anyList(), eq("Diario alimentare"), anyString(), anyString(), anyString());
    }

    @Test
    void onlyKnownHttpsPushServicesAreAccepted() {
        assertTrue(PushSender.allowedEndpoint("https://fcm.googleapis.com/fcm/send/abc"));
        assertTrue(PushSender.allowedEndpoint("https://updates.push.services.mozilla.com/wpush/v2/abc"));
        assertTrue(PushSender.allowedEndpoint("https://web.push.apple.com/QH4"));
        assertTrue(PushSender.allowedEndpoint("https://wns2-db5p.notify.windows.com/w/?token=x"));
        assertFalse(PushSender.allowedEndpoint("http://fcm.googleapis.com/fcm/send/abc"));
        assertFalse(PushSender.allowedEndpoint("https://localhost:8081/actuator"));
        assertFalse(PushSender.allowedEndpoint("https://169.254.169.254/latest"));
        assertFalse(PushSender.allowedEndpoint("https://evil.example/fcm.googleapis.com"));
        assertFalse(PushSender.allowedEndpoint("https://fcm.googleapis.com.evil.example/x"));
        assertFalse(PushSender.allowedEndpoint("https://user@fcm.googleapis.com/x"));
        assertFalse(PushSender.allowedEndpoint("non un url"));
    }

    @Test
    void remindersAndSubscriptionsAreValidated() {
        NotificationService service = new NotificationService(subs, settings, sender, new ObjectMapper(), Clock.fixed(MONDAY_21_ROME, ZoneOffset.UTC));
        var ok = new NotificationService.Reminders("Europe/Rome", true, "21:30", true, List.of(5, 1, 1), "07:05", false, 7, "08:00", true);
        var saved = service.saveReminders(USER, ok);
        assertEquals(List.of(1, 5), saved.workoutDays());
        assertEquals("07:05", saved.workoutTime());

        assertCode("INVALID_REMINDERS", () -> service.saveReminders(USER, new NotificationService.Reminders("Marte/Base", true, "21:00", false, List.of(), "08:00", false, 1, "08:00", null)));
        assertCode("INVALID_REMINDERS", () -> service.saveReminders(USER, new NotificationService.Reminders("Europe/Rome", true, "25:00", false, List.of(), "08:00", false, 1, "08:00", null)));
        assertCode("INVALID_REMINDERS", () -> service.saveReminders(USER, new NotificationService.Reminders("Europe/Rome", false, "21:00", true, List.of(), "08:00", false, 1, "08:00", null)));
        assertCode("INVALID_REMINDERS", () -> service.saveReminders(USER, new NotificationService.Reminders("Europe/Rome", false, "21:00", false, List.of(8), "08:00", false, 1, "08:00", null)));

        var badEndpoint = new NotificationService.SubscriptionRequest("https://evil.example/x",
            new NotificationService.SubscriptionRequest.Keys("BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4", "BTBZMqHH6r4Tts7J_aSIgg"));
        assertCode("INVALID_SUBSCRIPTION", () -> service.subscribe(USER, badEndpoint));
        var badKey = new NotificationService.SubscriptionRequest("https://fcm.googleapis.com/fcm/send/x",
            new NotificationService.SubscriptionRequest.Keys("AAAA", "BTBZMqHH6r4Tts7J_aSIgg"));
        assertCode("INVALID_SUBSCRIPTION", () -> service.subscribe(USER, badKey));

        when(sender.configured()).thenReturn(false);
        assertCode("PUSH_NOT_CONFIGURED", () -> service.sendTest(USER));
    }

    private static void assertCode(String code, org.junit.jupiter.api.function.Executable action) {
        assertEquals(code, assertThrows(NotificationService.InvalidRequestException.class, action).code());
    }
}
