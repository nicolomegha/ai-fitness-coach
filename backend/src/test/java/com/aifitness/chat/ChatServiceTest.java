package com.aifitness.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.aifitness.auth.User;
import com.aifitness.coach.CoachService;
import com.aifitness.coach.CoachEnricher;
import com.aifitness.fitness.FitnessProfile;
import com.aifitness.fitness.FitnessProfileRepository;
import com.aifitness.measurements.BodyMeasurement;
import com.aifitness.measurements.BodyMeasurementRepository;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ChatServiceTest {

    // 27/11/2026 alle 22:00 ora italiana.
    private static final Instant NOW = Instant.parse("2026-11-27T21:00:00Z");

    @Mock private ChatModel model;
    @Mock private FitnessProfileRepository profiles;
    @Mock private BodyMeasurementRepository measurements;

    private final UUID userId = UUID.randomUUID();
    private ChatService service;

    @BeforeEach
    void setUp() {
        service = new ChatService(model, profiles, measurements, Clock.fixed(NOW, ZoneOffset.UTC), 3);
        when(profiles.findByUser_Id(userId)).thenReturn(Optional.of(profile()));
        when(measurements.findByUserIdAndMeasuredAtGreaterThanEqualOrderByMeasuredAtAsc(any(), any())).thenReturn(List.of(
            new BodyMeasurement(userId, Instant.parse("2026-11-20T07:00:00Z"), new BigDecimal("78.6"), null, null, null)));
        when(model.reply(anyString(), anyList())).thenReturn("Risposta del coach");
    }

    private static List<ChatMessage> ask(String text) {
        return List.of(new ChatMessage("user", text));
    }

    @Test
    void sendsRulesAndUserDataAsSystemPrompt() {
        ChatResponse response = service.reply(userId, ask("Come sto andando?"));

        assertEquals("Risposta del coach", response.reply());
        assertEquals(2, response.remainingToday());
        ArgumentCaptor<String> system = ArgumentCaptor.forClass(String.class);
        verify(model).reply(system.capture(), anyList());
        assertTrue(system.getValue().contains("Non sei un medico"), "regole di sicurezza");
        assertTrue(system.getValue().contains("obiettivo: perdere peso"), system.getValue());
        assertTrue(system.getValue().contains("2026-11-20 | 78.6"), system.getValue());
    }

    @Test
    void sendsOnlyRecentHistoryStartingWithUser() {
        List<ChatMessage> long_ = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            long_.add(new ChatMessage("user", "domanda " + i));
            long_.add(new ChatMessage("assistant", "risposta " + i));
        }
        long_.add(new ChatMessage("user", "ultima domanda"));

        service.reply(userId, long_);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ChatMessage>> sent = ArgumentCaptor.forClass(List.class);
        verify(model).reply(anyString(), sent.capture());
        assertTrue(sent.getValue().size() <= ChatService.HISTORY_LIMIT);
        assertEquals("user", sent.getValue().get(0).role());
        assertEquals("ultima domanda", sent.getValue().get(sent.getValue().size() - 1).content());
    }

    @Test
    void lastMessageMustBeFromUser() {
        assertThrows(ChatService.InvalidConversationException.class,
            () -> service.reply(userId, List.of(new ChatMessage("assistant", "ciao"))));
        verifyNoInteractions(model);
    }

    @Test
    void requiresProfile() {
        when(profiles.findByUser_Id(userId)).thenReturn(Optional.empty());
        assertThrows(CoachService.ProfileRequiredException.class, () -> service.reply(userId, ask("ciao")));
        verifyNoInteractions(model);
    }

    @Test
    void enforcesDailyLimitPerUserUntilMidnight() {
        service.reply(userId, ask("1"));
        service.reply(userId, ask("2"));
        assertEquals(0, service.reply(userId, ask("3")).remainingToday());

        ChatService.DailyLimitException e = assertThrows(ChatService.DailyLimitException.class,
            () -> service.reply(userId, ask("4")));
        assertEquals(2 * 3600, e.retryAfterSeconds()); // dalle 22:00 a mezzanotte

        // Gli altri utenti hanno la loro quota.
        UUID other = UUID.randomUUID();
        when(profiles.findByUser_Id(other)).thenReturn(Optional.of(profile()));
        assertEquals(2, service.reply(other, ask("ciao")).remainingToday());
    }

    @Test
    void failedRepliesDoNotConsumeQuota() {
        when(model.reply(anyString(), anyList())).thenThrow(new ChatModel.UnavailableException("down", null));
        for (int i = 0; i < 5; i++) {
            assertThrows(ChatModel.UnavailableException.class, () -> service.reply(userId, ask("ciao")));
        }

        doReturn("ok").when(model).reply(anyString(), anyList());
        assertEquals(2, service.reply(userId, ask("ciao")).remainingToday());
    }

    /** Assistente del menu finto: menu di oggi fisso e proposta solo per i messaggi che chiedono "pollo". */
    private ChatService withMenu() {
        MenuAssistant menu = new MenuAssistant() {
            @Override public Optional<String> todayMenu(UUID u) { return Optional.of("Lunedì\n- LUNCH (Pranzo): Salmone fresco 150 g\n"); }
            @Override public boolean hasMenu(UUID u) { return true; }
            @Override public Optional<Proposal> propose(UUID u, List<ChatMessage> c) {
                return c.get(c.size() - 1).content().contains("pollo")
                    ? Optional.of(new Proposal("Ti propongo il pollo.", UUID.randomUUID(),
                        List.of(new Change(1, "LUNCH", "Lunedì, pranzo", "Salmone fresco", "Petto di pollo", 1, 250))))
                    : Optional.empty();
            }
        };
        return new ChatService(model, profiles, measurements, CoachEnricher.NONE, menu, Clock.fixed(NOW, ZoneOffset.UTC), 3);
    }

    @Test
    void menuChangeRequestsReturnAProposalInsteadOfAReply() {
        ChatResponse r = withMenu().reply(userId, ask("Sostituisci il salmone di lunedì con il pollo"));

        assertEquals("Ti propongo il pollo.", r.reply());
        assertEquals("Petto di pollo", r.proposal().changes().get(0).to());
        assertEquals(2, r.remainingToday()); // conta come un messaggio
        verify(model, never()).reply(anyString(), anyList());
    }

    @Test
    void theCoachSeesTodaysMenu() {
        ChatResponse r = withMenu().reply(userId, ask("Cosa mangio a pranzo?"));

        assertEquals(null, r.proposal());
        ArgumentCaptor<String> system = ArgumentCaptor.forClass(String.class);
        verify(model).reply(system.capture(), anyList());
        assertTrue(system.getValue().contains("Menu consigliato di oggi"));
        assertTrue(system.getValue().contains("Salmone fresco 150 g"));
    }

    private static FitnessProfile profile() {
        FitnessProfile p = new FitnessProfile(new User("chat@example.test", "hash"));
        p.setHeightCm(180);
        p.setWeightKg(new BigDecimal("78.60"));
        p.setBirthDate(LocalDate.of(1995, 5, 10));
        p.setFitnessGoal("WEIGHT_LOSS");
        p.setExperienceLevel("INTERMEDIATE");
        p.setTrainingDaysPerWeek(3);
        return p;
    }
}
