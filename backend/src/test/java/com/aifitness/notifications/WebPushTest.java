package com.aifitness.notifications;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;

class WebPushTest {

    /** Lato browser: decifra come farebbe il service worker (RFC 8291). */
    private static byte[] decrypt(byte[] body, KeyPair ua, byte[] auth) throws Exception {
        ByteBuffer in = ByteBuffer.wrap(body);
        byte[] salt = new byte[16];
        in.get(salt);
        int rs = in.getInt();
        byte[] asPublic = new byte[in.get() & 0xff];
        in.get(asPublic);
        assertEquals(4096, rs);
        byte[] ciphertext = new byte[in.remaining()];
        in.get(ciphertext);

        KeyAgreement ka = KeyAgreement.getInstance("ECDH");
        ka.init(ua.getPrivate());
        ka.doPhase(WebPush.publicKey(asPublic), true);
        byte[] uaPublic = WebPush.rawPublic((ECPublicKey) ua.getPublic());
        byte[] ikm = WebPush.hkdf(auth, ka.generateSecret(),
            WebPush.concat("WebPush: info".getBytes(StandardCharsets.US_ASCII), new byte[] {0}, uaPublic, asPublic), 32);
        byte[] cek = WebPush.hkdf(salt, ikm, WebPush.concat("Content-Encoding: aes128gcm".getBytes(StandardCharsets.US_ASCII), new byte[] {0}), 16);
        byte[] nonce = WebPush.hkdf(salt, ikm, WebPush.concat("Content-Encoding: nonce".getBytes(StandardCharsets.US_ASCII), new byte[] {0}), 12);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(cek, "AES"), new GCMParameterSpec(128, nonce));
        byte[] padded = c.doFinal(ciphertext);
        assertEquals(2, padded[padded.length - 1]); // delimitatore dell'ultimo record
        return Arrays.copyOf(padded, padded.length - 1);
    }

    @Test
    void theBrowserCanDecryptWhatWeSend() throws Exception {
        KeyPair ua = WebPush.newKeyPair();
        byte[] auth = new byte[16];
        new java.security.SecureRandom().nextBytes(auth);
        byte[] payload = "{\"title\":\"FormaAI\",\"body\":\"Ciao àèì\"}".getBytes(StandardCharsets.UTF_8);

        byte[] body = WebPush.encrypt(payload, WebPush.rawPublic((ECPublicKey) ua.getPublic()), auth);
        assertArrayEquals(payload, decrypt(body, ua, auth));
    }

    /** Esempio dell'RFC 8291, sezione 5: stesso risultato byte per byte. */
    @Test
    void matchesTheRfc8291Example() throws Exception {
        ECPrivateKey asPriv = WebPush.privateKey(WebPush.b64("yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw"));
        ECPublicKey asPub = WebPush.publicKey(WebPush.b64(
            "BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8"));
        byte[] uaPublic = WebPush.b64("BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4");
        byte[] auth = WebPush.b64("BTBZMqHH6r4Tts7J_aSIgg");
        byte[] salt = WebPush.b64("DGv6ra1nlYgDCS1FRnbzlw");

        byte[] body = WebPush.encrypt("When I grow up, I want to be a watermelon".getBytes(StandardCharsets.US_ASCII),
            uaPublic, auth, new KeyPair(asPub, asPriv), salt);
        assertEquals("DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8w"
            + "EqKK6PBru3jl7A_yl95bQpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN", WebPush.b64(body));
    }

    @Test
    void vapidTokenIsAValidEs256Jwt() throws Exception {
        KeyPair server = WebPush.newKeyPair();
        String pub = WebPush.b64(WebPush.rawPublic((ECPublicKey) server.getPublic()));
        String header = WebPush.vapidAuthorization("https://fcm.googleapis.com/fcm/send/abc", "mailto:a@b.it",
            (ECPrivateKey) server.getPrivate(), pub, 1_900_000_000L);

        assertTrue(header.startsWith("vapid t=") && header.endsWith(", k=" + pub));
        String jwt = header.substring("vapid t=".length(), header.indexOf(','));
        String[] parts = jwt.split("\\.");
        String claims = new String(WebPush.b64(parts[1]), StandardCharsets.UTF_8);
        assertEquals("{\"aud\":\"https://fcm.googleapis.com\",\"exp\":1900000000,\"sub\":\"mailto:a@b.it\"}", claims);
        Signature verifier = Signature.getInstance("SHA256withECDSAinP1363Format");
        verifier.initVerify(server.getPublic());
        verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertTrue(verifier.verify(WebPush.b64(parts[2])));
        assertEquals(64, WebPush.b64(parts[2]).length);
    }

    @Test
    void rawKeysRoundTrip() throws Exception {
        KeyPair kp = WebPush.newKeyPair();
        byte[] rawPub = WebPush.rawPublic((ECPublicKey) kp.getPublic());
        byte[] rawPriv = WebPush.rawPrivate((ECPrivateKey) kp.getPrivate());
        assertEquals(65, rawPub.length);
        assertEquals(32, rawPriv.length);
        assertEquals(kp.getPublic(), WebPush.publicKey(rawPub));
        assertEquals(((ECPrivateKey) kp.getPrivate()).getS(), WebPush.privateKey(rawPriv).getS());
    }
}
