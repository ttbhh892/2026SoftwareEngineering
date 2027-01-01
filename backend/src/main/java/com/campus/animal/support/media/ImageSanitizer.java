package com.campus.animal.support.media;

import com.campus.animal.support.web.BusinessException;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.springframework.http.HttpStatus;

final class ImageSanitizer {
    static final int MAX_BYTES = 10 * 1024 * 1024;
    private static final long MAX_PIXELS = 20_000_000;

    private ImageSanitizer() {}

    static SanitizedImage sanitize(byte[] input) {
        if (input.length == 0) throw invalid();
        if (input.length > MAX_BYTES) throw tooLarge();

        boolean jpeg = input.length >= 3 && (input[0] & 0xff) == 0xff
                && (input[1] & 0xff) == 0xd8 && (input[2] & 0xff) == 0xff;
        boolean png = input.length >= 8 && (input[0] & 0xff) == 0x89
                && input[1] == 'P' && input[2] == 'N' && input[3] == 'G'
                && (input[4] & 0xff) == 13 && (input[5] & 0xff) == 10
                && (input[6] & 0xff) == 26 && (input[7] & 0xff) == 10;
        if (!jpeg && !png) throw invalid();

        try (var stream = ImageIO.createImageInputStream(new ByteArrayInputStream(input))) {
            if (stream == null) throw invalid();
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw invalid();
            var reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                String format = reader.getFormatName();
                if (jpeg && !format.equalsIgnoreCase("JPEG") || png && !format.equalsIgnoreCase("PNG")) {
                    throw invalid();
                }
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || (long) width * height > MAX_PIXELS) throw invalid();
                BufferedImage decoded = reader.read(0);
                if (decoded == null) throw invalid();
                // Draw only pixel data into a fresh image. Original metadata, including EXIF GPS, is discarded.
                BufferedImage clean = new BufferedImage(width, height,
                        jpeg ? BufferedImage.TYPE_INT_RGB : BufferedImage.TYPE_INT_ARGB);
                Graphics2D graphics = clean.createGraphics();
                try {
                    graphics.drawImage(decoded, 0, 0, null);
                } finally {
                    graphics.dispose();
                }
                var output = new ByteArrayOutputStream();
                if (!ImageIO.write(clean, jpeg ? "jpeg" : "png", output)) throw invalid();
                byte[] bytes = output.toByteArray();
                if (bytes.length > MAX_BYTES) throw tooLarge();
                return new SanitizedImage(bytes, jpeg ? "image/jpeg" : "image/png");
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException ex) {
            if (ex instanceof BusinessException business) throw business;
            throw invalid();
        }
    }

    static BusinessException tooLarge() {
        return new BusinessException("PAYLOAD_TOO_LARGE", "图片不能超过10 MiB", HttpStatus.PAYLOAD_TOO_LARGE);
    }

    private static BusinessException invalid() {
        return new BusinessException("INVALID_IMAGE", "仅支持有效的JPEG或PNG图片，像素不得超过2000万", HttpStatus.UNPROCESSABLE_ENTITY);
    }

    record SanitizedImage(byte[] bytes, String mimeType) {}
}
