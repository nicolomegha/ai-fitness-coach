package com.aifitness.nutrition;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Base64;

import org.junit.jupiter.api.Test;

import com.aifitness.chat.JpegImage;

class PhotoImageValidationTest {

    private static String jpeg() {
        byte[] b = new byte[200];
        Arrays.fill(b, (byte) 1);
        b[0] = (byte) 0xFF;
        b[1] = (byte) 0xD8;
        b[2] = (byte) 0xFF;
        return Base64.getEncoder().encodeToString(b);
    }

    @Test
    void acceptsOnlyJpegWithOrWithoutDataPrefix() {
        String b64 = jpeg();
        assertEquals(b64, JpegImage.base64(b64));
        assertEquals(b64, JpegImage.base64("data:image/jpeg;base64," + b64));

        byte[] png = new byte[200];
        png[0] = (byte) 0x89; png[1] = 'P'; png[2] = 'N'; png[3] = 'G';
        String pngB64 = Base64.getEncoder().encodeToString(png);
        assertThrows(JpegImage.InvalidImageException.class, () -> JpegImage.base64(pngB64));
        assertThrows(JpegImage.InvalidImageException.class, () -> JpegImage.base64("data:image/png;base64," + b64));
        assertThrows(JpegImage.InvalidImageException.class, () -> JpegImage.base64("non è base64 !!"));
        assertThrows(JpegImage.InvalidImageException.class, () -> JpegImage.base64("/9j/"));
    }
}
