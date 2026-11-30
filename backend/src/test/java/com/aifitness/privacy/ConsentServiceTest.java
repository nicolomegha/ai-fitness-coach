package com.aifitness.privacy;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import com.aifitness.chat.ChatMessage;
import com.aifitness.chat.ChatModel;
import com.aifitness.chat.GroqChatModel;

class ConsentServiceTest {

    private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    private final ConsentRepository repo = mock(ConsentRepository.class);
    private final ConsentService service = new ConsentService(repo, Clock.fixed(NOW, ZoneOffset.UTC), "2026-12-01");

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    private void last(String type, boolean granted, String version) {
        when(repo.findFirstByUserIdAndTypeOrderByCreatedAtDesc(USER, type))
            .thenReturn(Optional.of(new Consent(USER, type, granted, version, NOW.minusSeconds(60))));
    }

    @Test
    void validOnlyIfLastChoiceIsYesForTheCurrentPolicy() {
        assertFalse(service.hasHealthDataConsent(USER)); // mai chiesto
        assertNull(service.status(USER).healthData().at());

        last(ConsentService.HEALTH_DATA, true, "2026-12-01");
        assertTrue(service.hasHealthDataConsent(USER));

        last(ConsentService.HEALTH_DATA, true, "2026-01-01"); // informativa cambiata: va richiesto
        assertFalse(service.hasHealthDataConsent(USER));
        assertFalse(service.status(USER).healthData().upToDate());

        last(ConsentService.AI_PROCESSING, false, "2026-12-01"); // revocato
        assertFalse(service.hasAiConsent(USER));
        assertThrows(ChatModel.ConsentRequiredException.class, () -> service.requireAiConsent(USER));
    }

    @Test
    void everyChoiceIsANewRecordWithThePolicyVersion() {
        service.record(USER, ConsentService.AI_PROCESSING, false);
        verify(repo).save(org.mockito.ArgumentMatchers.argThat(c -> c.getUserId().equals(USER)
            && c.getType().equals("AI_PROCESSING") && !c.isGranted()
            && c.getPolicyVersion().equals("2026-12-01") && c.getCreatedAt().equals(NOW)));
        assertThrows(IllegalArgumentException.class, () -> service.record(USER, "MARKETING", true));
    }

    @Test
    void groqIsNeverCalledWithoutAiConsent() {
        GroqChatModel groq = mock(GroqChatModel.class);
        when(groq.reply(anyString(), any())).thenReturn("ciao");
        ConsentGuardedChatModel guarded = new ConsentGuardedChatModel(groq, service);
        List<ChatMessage> messages = List.of(new ChatMessage("user", "ciao"));

        // Nessun utente autenticato: non si inoltra nulla.
        assertThrows(ChatModel.ConsentRequiredException.class, () -> guarded.reply("s", messages));

        Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject(USER.toString()).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
        last(ConsentService.AI_PROCESSING, false, "2026-12-01");
        assertThrows(ChatModel.ConsentRequiredException.class, () -> guarded.reply("s", messages));
        assertThrows(ChatModel.ConsentRequiredException.class, () -> guarded.replyJson("s", "u", 100));
        verify(groq, never()).reply(anyString(), any());
        verify(groq, never()).replyJson(anyString(), anyString(), eq(100));

        last(ConsentService.AI_PROCESSING, true, "2026-12-01");
        assertTrue("ciao".equals(guarded.reply("s", messages)));
    }

    @Test
    void consentRequiredFallsBackLikeAMissingKey() {
        // I servizi con un piano di riserva a regole intercettano NotConfiguredException.
        assertTrue(new ChatModel.ConsentRequiredException() instanceof ChatModel.NotConfiguredException);
    }
}
