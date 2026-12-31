package com.campus.animal.support.media;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.campus.animal.support.web.BusinessException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ImageSanitizerTests {
    @Test
    void stripsJpegApplicationMetadataBeforeStorage() throws Exception {
        byte[] jpeg = image("jpeg");
        byte[] marker = "Exif\0\0GPS_TEST_MARKER".getBytes(StandardCharsets.US_ASCII);
        var withMetadata = new ByteArrayOutputStream();
        withMetadata.write(jpeg, 0, 2);
        withMetadata.write(new byte[] {(byte) 0xff, (byte) 0xe1, 0, (byte) (marker.length + 2)});
        withMetadata.write(marker);
        withMetadata.write(jpeg, 2, jpeg.length - 2);

        var clean = ImageSanitizer.sanitize(withMetadata.toByteArray());

        assertEquals("image/jpeg", clean.mimeType());
        assertFalse(new String(clean.bytes(), StandardCharsets.ISO_8859_1).contains("GPS_TEST_MARKER"));
        assertEquals(2, ImageIO.read(new ByteArrayInputStream(clean.bytes())).getWidth());
    }

    @Test
    void acceptsPngAndRejectsSpoofedHeader() throws Exception {
        var clean = ImageSanitizer.sanitize(image("png"));
        assertEquals("image/png", clean.mimeType());
        assertArrayEquals(new byte[] {(byte) 0x89, 'P', 'N', 'G'},
                java.util.Arrays.copyOf(clean.bytes(), 4));
        assertEquals("INVALID_IMAGE", assertThrows(BusinessException.class,
                () -> ImageSanitizer.sanitize(new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 0, 0}))
                .code());
    }

    private byte[] image(String format) throws Exception {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), format, output);
        return output.toByteArray();
    }
}
