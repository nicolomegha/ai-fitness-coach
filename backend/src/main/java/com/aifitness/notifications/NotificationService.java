package com.aifitness.notifications;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aifitness.observability.AppMetrics;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Iscrizioni alle notifiche push e promemoria dell'utente. */
@Service
public class NotificationService {

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");

    private final PushSubscriptionRepository subscriptions;
    private final ReminderSettingsRepository settings;
    private final PushSender sender;
    private final ObjectMapper json;
    private final Clock clock;

    public NotificationService(PushSubscriptionRepository subscriptions, ReminderSettingsRepository settings,
                               PushSender sender, ObjectMapper json, Clock clock) {
        this.subscriptions = subscriptions;
        this.settings = settings;
        this.sender = sender;
        this.json = json;
        this.clock = clock;
    }

    /** Promemoria: orari "HH:mm" nel fuso indicato; workoutDays e weighDay con 1 = lunedì. */
    public record Reminders(String timezone, boolean diaryEnabled, String diaryTime, boolean workoutEnabled,
                            List<Integer> workoutDays, String workoutTime, boolean weighEnabled, int weighDay,
                            String weighTime, Boolean checkinEnabled) {}

    /** @param available le notifiche push sono configurate sul server */
    public record Config(boolean available, String publicKey, long devices, Reminders reminders) {}

    public record SubscriptionRequest(String endpoint, Keys keys) {
        public record Keys(String p256dh, String auth) {}
    }

    @Transactional(readOnly = true)
    public Config config(UUID userId) {
        return new Config(sender.configured(), sender.publicKey(), subscriptions.countByUserId(userId), reminders(userId));
    }

    /** Registra (o riassegna a questo utente) l'iscrizione del browser. */
    @Transactional
    public void subscribe(UUID userId, SubscriptionRequest req) {
        if (req == null || req.endpoint() == null || req.keys() == null || !PushSender.allowedEndpoint(req.endpoint())
            || req.endpoint().length() > 1000) {
            throw new InvalidRequestException("INVALID_SUBSCRIPTION");
        }
        try {
            byte[] p256dh = WebPush.b64(req.keys().p256dh());
            byte[] auth = WebPush.b64(req.keys().auth());
            WebPush.publicKey(p256dh);
            if (auth.length != 16) throw new IllegalArgumentException();
        } catch (Exception e) {
            throw new InvalidRequestException("INVALID_SUBSCRIPTION");
        }
        PushSubscription sub = subscriptions.findByEndpoint(req.endpoint())
            .orElseGet(() -> new PushSubscription(userId, req.endpoint(), req.keys().p256dh(), req.keys().auth(), clock.instant()));
        // Stesso browser usato da un altro account: l'iscrizione passa all'utente attuale.
        sub.userId = userId;
        sub.p256dh = req.keys().p256dh();
        sub.auth = req.keys().auth();
        subscriptions.save(sub);
    }

    @Transactional
    public void unsubscribe(UUID userId, String endpoint) {
        subscriptions.findByEndpoint(endpoint).filter(s -> s.userId.equals(userId)).ifPresent(subscriptions::delete);
    }

    @Transactional(readOnly = true)
    public Reminders reminders(UUID userId) {
        return settings.findById(userId).map(NotificationService::toDto)
            .orElse(new Reminders("Europe/Rome", false, "21:00", false, List.of(1, 3, 5), "18:30", false, 1, "08:00", false));
    }

    @Transactional
    public Reminders saveReminders(UUID userId, Reminders r) {
        if (r == null) throw new InvalidRequestException("INVALID_REMINDERS");
        try {
            ZoneId.of(r.timezone());
        } catch (DateTimeException | NullPointerException e) {
            throw new InvalidRequestException("INVALID_REMINDERS");
        }
        List<Integer> days = r.workoutDays() == null ? List.of() : r.workoutDays().stream().distinct().sorted().toList();
        if (days.stream().anyMatch(d -> d < 1 || d > 7) || r.weighDay() < 1 || r.weighDay() > 7) {
            throw new InvalidRequestException("INVALID_REMINDERS");
        }
        if (r.workoutEnabled() && days.isEmpty()) throw new InvalidRequestException("INVALID_REMINDERS");
        ReminderSettings s = settings.findById(userId).orElseGet(() -> new ReminderSettings(userId));
        s.timezone = r.timezone();
        s.diaryEnabled = r.diaryEnabled();
        s.diaryTime = time(r.diaryTime());
        s.workoutEnabled = r.workoutEnabled();
        s.workoutDays = days.stream().map(String::valueOf).collect(Collectors.joining(","));
        s.workoutTime = time(r.workoutTime());
        s.weighEnabled = r.weighEnabled();
        s.weighDay = r.weighDay();
        s.weighTime = time(r.weighTime());
        s.checkinEnabled = Boolean.TRUE.equals(r.checkinEnabled());
        s.updatedAt = clock.instant();
        settings.save(s);
        return toDto(s);
    }

    /** Notifica di prova a tutti i dispositivi dell'utente. @return quanti l'hanno ricevuta */
    @Transactional
    public int sendTest(UUID userId) {
        if (!sender.configured()) throw new InvalidRequestException("PUSH_NOT_CONFIGURED");
        List<PushSubscription> subs = subscriptions.findByUserId(userId);
        if (subs.isEmpty()) throw new InvalidRequestException("NO_SUBSCRIPTION");
        AppMetrics.reminder("test");
        return sendToUser(subs, "FormaAI", "Le notifiche funzionano: riceverai qui i tuoi promemoria.", "/?view=profile", "test");
    }

    /** Invia a tutti i dispositivi; rimuove le iscrizioni scadute. @return invii riusciti */
    @Transactional
    public int sendToUser(List<PushSubscription> subs, String title, String body, String url, String tag) {
        String payload;
        try {
            payload = json.writeValueAsString(java.util.Map.of("title", title, "body", body, "url", url, "tag", tag));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        int sent = 0;
        for (PushSubscription s : subs) {
            switch (sender.send(s, payload)) {
                case SENT -> {
                    s.lastSuccessAt = clock.instant();
                    subscriptions.save(s);
                    sent++;
                }
                case GONE -> subscriptions.delete(s);
                case FAILED -> { }
            }
        }
        return sent;
    }

    private static LocalTime time(String hhmm) {
        try {
            return LocalTime.parse(hhmm, HH_MM);
        } catch (Exception e) {
            throw new InvalidRequestException("INVALID_REMINDERS");
        }
    }

    static Reminders toDto(ReminderSettings s) {
        List<Integer> days = s.workoutDays.isBlank() ? List.of()
            : Arrays.stream(s.workoutDays.split(",")).map(Integer::valueOf).toList();
        return new Reminders(s.timezone, s.diaryEnabled, HH_MM.format(s.diaryTime), s.workoutEnabled, days,
            HH_MM.format(s.workoutTime), s.weighEnabled, s.weighDay, HH_MM.format(s.weighTime), s.checkinEnabled);
    }

    public static class InvalidRequestException extends RuntimeException {
        private final String code;

        public InvalidRequestException(String code) {
            super(code);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }
}
