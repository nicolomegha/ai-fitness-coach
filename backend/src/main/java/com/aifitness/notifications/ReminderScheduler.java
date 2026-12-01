package com.aifitness.notifications;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.aifitness.measurements.BodyMeasurementRepository;
import com.aifitness.nutrition.FoodEntryRepository;
import com.aifitness.observability.AppMetrics;
import com.aifitness.privacy.ConsentService;
import com.aifitness.training.WorkoutRepository;

/**
 * Ogni minuto controlla i promemoria in scadenza e li invia solo se servono: diario senza pasti oggi, giorno di
 * allenamento senza allenamento registrato, pesata settimanale senza peso negli ultimi 6 giorni. Nessun invio a chi
 * ha revocato il consenso ai dati sulla salute.
 */
@Component
public class ReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReminderScheduler.class);

    private final ReminderSettingsRepository settings;
    private final PushSubscriptionRepository subscriptions;
    private final NotificationService notifications;
    private final PushSender sender;
    private final FoodEntryRepository food;
    private final WorkoutRepository workouts;
    private final BodyMeasurementRepository measurements;
    private final ConsentService consents;
    private final TransactionTemplate tx;
    private final Clock clock;

    public ReminderScheduler(ReminderSettingsRepository settings, PushSubscriptionRepository subscriptions,
                             NotificationService notifications, PushSender sender, FoodEntryRepository food,
                             WorkoutRepository workouts, BodyMeasurementRepository measurements, ConsentService consents,
                             TransactionTemplate tx, Clock clock) {
        this.settings = settings;
        this.subscriptions = subscriptions;
        this.notifications = notifications;
        this.sender = sender;
        this.food = food;
        this.workouts = workouts;
        this.measurements = measurements;
        this.consents = consents;
        this.tx = tx;
        this.clock = clock;
    }

    @Scheduled(cron = "0 * * * * *")
    public void run() {
        if (!sender.configured()) return;
        Instant now = clock.instant();
        for (ReminderSettings s : settings.findActive()) {
            try {
                check(s, now);
            } catch (RuntimeException e) {
                log.warn("Promemoria non elaborato: {}", e.getClass().getSimpleName());
            }
        }
    }

    /** Elabora i promemoria di un utente all'istante dato (pubblico per i test). */
    void check(ReminderSettings s, Instant now) {
        ZonedDateTime local = now.atZone(ZoneId.of(s.timezone)).truncatedTo(ChronoUnit.MINUTES);
        LocalTime time = local.toLocalTime();
        LocalDate today = local.toLocalDate();
        int weekday = local.getDayOfWeek().getValue();

        boolean diaryDue = s.diaryEnabled && time.equals(s.diaryTime);
        boolean workoutDue = s.workoutEnabled && time.equals(s.workoutTime) && days(s.workoutDays).contains(weekday);
        boolean weighDue = s.weighEnabled && time.equals(s.weighTime) && weekday == s.weighDay;
        boolean checkinDue = s.checkinEnabled && weekday == 1 && time.equals(CHECKIN_TIME);
        if (!diaryDue && !workoutDue && !weighDue && !checkinDue) return;
        if (!consents.hasHealthDataConsent(s.userId)) return;
        List<PushSubscription> subs = subscriptions.findByUserId(s.userId);
        if (subs.isEmpty()) return;

        if (diaryDue && food.findByUserIdAndEatenOnOrderByCreatedAtAsc(s.userId, today).isEmpty()
            && claimed(() -> settings.claimDiary(s.userId, today))) {
            send(subs, "Diario alimentare", "Non hai ancora registrato i pasti di oggi: bastano pochi secondi.", "/?view=nutrition", "diary");
        }
        if (workoutDue && workouts.findWithSets(s.userId, today, today).isEmpty()
            && claimed(() -> settings.claimWorkout(s.userId, today))) {
            send(subs, "Allenamento", "Oggi è un giorno di allenamento: quando hai finito, registralo.", "/?view=training", "workout");
        }
        if (checkinDue && claimed(() -> settings.claimCheckin(s.userId, today))) {
            send(subs, "Check-in settimanale", "Il riepilogo della settimana è pronto: com'è andata e cosa migliorare.", "/?view=home", "checkin");
        }
        if (weighDue && !weighedRecently(s.userId, now) && claimed(() -> settings.claimWeigh(s.userId, today))) {
            send(subs, "Pesata settimanale", "È il giorno della pesata: al mattino, a digiuno, sempre nelle stesse condizioni.", "/?view=progress", "weigh");
        }
    }

    static final LocalTime CHECKIN_TIME = LocalTime.of(9, 0);

    private boolean weighedRecently(java.util.UUID userId, Instant now) {
        return measurements.findFirstByUserIdAndWeightKgIsNotNullOrderByMeasuredAtDesc(userId)
            .map(m -> m.getMeasuredAt().isAfter(now.minus(6, ChronoUnit.DAYS)))
            .orElse(false);
    }

    private boolean claimed(java.util.function.IntSupplier claim) {
        Integer rows = tx.execute(status -> claim.getAsInt());
        return rows != null && rows == 1;
    }

    private void send(List<PushSubscription> subs, String title, String body, String url, String kind) {
        AppMetrics.reminder(kind);
        tx.executeWithoutResult(status -> notifications.sendToUser(subs, title, body, url, kind));
    }

    private static List<Integer> days(String csv) {
        return csv.isBlank() ? List.of() : Arrays.stream(csv.split(",")).map(Integer::valueOf).toList();
    }
}
