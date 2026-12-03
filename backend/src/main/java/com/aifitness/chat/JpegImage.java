package com.aifitness.chat;

import java.util.Base64;

/** Immagine JPEG inviata dal browser in base64 (con o senza prefisso data:), da passare al modello che legge le immagini. */
public final class JpegImage {

    /** Circa 2 MB di JPEG: le foto vengono ridimensionate nel browser prima dell'invio. */
    public static final int MAX_BASE64 = 2_800_000;

    private JpegImage() {}

    /** Toglie l'eventuale prefisso e controlla che sia davvero un JPEG. */
    public static String base64(String image) {
        String b64 = image.trim();
        int comma = b64.indexOf(',');
        if (b64.startsWith("data:")) {
            if (comma < 0 || !b64.substring(0, comma).equals("data:image/jpeg;base64")) throw new InvalidImageException();
            b64 = b64.substring(comma + 1);
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(b64);
        } catch (IllegalArgumentException e) {
            throw new InvalidImageException();
        }
        if (bytes.length < 100 || (bytes[0] & 0xff) != 0xFF || (bytes[1] & 0xff) != 0xD8 || (bytes[2] & 0xff) != 0xFF) {
            throw new InvalidImageException();
        }
        return b64;
    }

    public static class InvalidImageException extends RuntimeException {
        public InvalidImageException() {
            super("Invalid image");
        }
    }
}
