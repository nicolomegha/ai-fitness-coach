package com.aifitness.notifications;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import java.security.interfaces.ECPrivateKey;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.aifitness.observability.AppMetrics;

/**
 * Invia le notifiche push ai servizi dei browser. Senza chiavi VAPID ({@code VAPID_PUBLIC_KEY},
 * {@code VAPID_PRIVATE_KEY}) le notifiche sono disattivate.
 */
@Component
public class PushSender {

    private static final Logger log = LoggerFactory.getLogger(PushSender.class);

    /**
     * Solo servizi push noti: il server invia richieste all'indirizzo ricevuto dal browser, e senza questo controllo
     * potrebbe essere usato per raggiungere indirizzi interni (SSRF).
     */
    static final List<String> ALLOWED_HOST_SUFFIXES = List.of(
        ".googleapis.com", ".mozilla.com", ".mozaws.net", ".push.apple.com", ".notify.windows.com");

    public enum Result { SENT, GONE, FAILED }

    private final HttpClient http;
    private final Clock clock;
    private final String subject;
    private final String publicKey;
    private final ECPrivateKey privateKey;

    public PushSender(Clock clock,
                      @Value("${app.push.vapid-public-key:}") String publicKey,
                      @Value("${app.push.vapid-private-key:}") String privateKey,
                      @Value("${app.push.subject:mailto:admin@formaai.local}") String subject) {
        this.clock = clock;
        this.subject = subject;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        ECPrivateKey priv = null;
        String pub = null;
        if (!publicKey.isBlank() && !privateKey.isBlank()) {
            try {
                WebPush.publicKey(WebPush.b64(publicKey.trim()));
                priv = WebPush.privateKey(WebPush.b64(privateKey.trim()));
                pub = publicKey.trim();
            } catch (GeneralSecurityException | IllegalArgumentException e) {
                log.error("Chiavi VAPID non valide: notifiche push disattivate");
            }
        } else {
            log.info("Notifiche push disattivate: imposta VAPID_PUBLIC_KEY e VAPID_PRIVATE_KEY per attivarle");
        }
        this.publicKey = pub;
        this.privateKey = priv;
    }

    public boolean configured() {
        return privateKey != null;
    }

    public String publicKey() {
        return publicKey;
    }

    /** L'endpoint è un indirizzo HTTPS di un servizio push noto? */
    static boolean allowedEndpoint(String endpoint) {
        try {
            URI uri = URI.create(endpoint);
            String host = uri.getHost();
            return "https".equals(uri.getScheme()) && host != null && uri.getUserInfo() == null
                && ALLOWED_HOST_SUFFIXES.stream().anyMatch(host.toLowerCase(Locale.ROOT)::endsWith);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public Result send(PushSubscription sub, String payloadJson) {
        if (!configured() || !allowedEndpoint(sub.endpoint)) return Result.FAILED;
        try {
            byte[] body = WebPush.encrypt(payloadJson.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                WebPush.b64(sub.p256dh), WebPush.b64(sub.auth));
            String authorization = WebPush.vapidAuthorization(sub.endpoint, subject, privateKey, publicKey,
                clock.instant().plus(Duration.ofHours(12)).getEpochSecond());
            HttpRequest request = HttpRequest.newBuilder(URI.create(sub.endpoint))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", authorization)
                .header("Content-Encoding", "aes128gcm")
                .header("Content-Type", "application/octet-stream")
                .header("TTL", "43200")
                .header("Urgency", "normal")
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();
            int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status >= 200 && status < 300) {
                AppMetrics.push("sent");
                return Result.SENT;
            }
            if (status == 404 || status == 410) {
                AppMetrics.push("gone");
                return Result.GONE; // iscrizione scaduta o revocata dal browser
            }
            log.warn("Notifica push rifiutata dal servizio: HTTP {}", status);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.warn("Notifica push non inviata: {}", e.getClass().getSimpleName());
        }
        AppMetrics.push("failed");
        return Result.FAILED;
    }
}
