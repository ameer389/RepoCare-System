package com.repocare.backend.meal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;

/** MA-2 / MA-3: every upload is decoded; the provider copy is an upright JPEG within the size limits. */
class MealImagePreparerTests {

    private static final int PROVIDER_BASE64_LIMIT = 5_000_000;

    private final MealImagePreparer preparer = new MealImagePreparer();

    @Test
    void jpegPngAndWebpAreDecodedAndSentAsJpeg() {
        assertPrepared(preparer.prepare(MealTestImages.jpeg(640, 480), "image/jpeg"), 640, 480);
        assertPrepared(preparer.prepare(MealTestImages.png(300, 200), "image/png"), 300, 200);
        assertPrepared(preparer.prepare(MealTestImages.WEBP_LOSSLESS, "image/webp"), 1, 1);
        assertPrepared(preparer.prepare(MealTestImages.WEBP_LOSSY, "image/webp"), 1, 1);
    }

    @Test
    void largeImageIsDownscaledToA1568PixelLongEdge() {
        MealImagePreparer.PreparedImage landscape = preparer.prepare(MealTestImages.png(4000, 3000), "image/png");
        MealImagePreparer.PreparedImage portrait = preparer.prepare(MealTestImages.jpeg(2000, 5000), "image/jpeg");

        assertPrepared(landscape, 1568, 1176);
        assertPrepared(portrait, 627, 1568);
    }

    @Test
    void incompressibleImageNearTheUploadLimitStaysUnderTheProviderLimit() {
        byte[] upload = MealTestImages.noisePng(1250, 1250, 42);
        assertThat(upload.length).isBetween(4 * 1024 * 1024, 5 * 1024 * 1024);
        // The raw upload would exceed the provider's 5 MB base64 limit (the MA-2 failure).
        assertThat(Base64.getEncoder().encodeToString(upload).length()).isGreaterThan(PROVIDER_BASE64_LIMIT);

        MealImagePreparer.PreparedImage prepared = preparer.prepare(upload, "image/png");

        assertThat(prepared.bytes().length).isLessThanOrEqualTo(MealImagePreparer.MAX_PROVIDER_BYTES);
        assertThat(Base64.getEncoder().encodeToString(prepared.bytes()).length())
                .isLessThanOrEqualTo(PROVIDER_BASE64_LIMIT);
    }

    @Test
    void exifOrientationIsAppliedBeforeReEncoding() {
        // Stored 200x100 with orientation 6 (rotate 90 degrees clockwise): displayed 100x200, red corner top-right.
        for (boolean littleEndian : new boolean[]{true, false}) {
            byte[] upload = MealTestImages.withExifOrientation(MealTestImages.markedJpeg(200, 100), 6, littleEndian);

            MealImagePreparer.PreparedImage prepared = preparer.prepare(upload, "image/jpeg");

            assertThat(prepared.width()).isEqualTo(100);
            assertThat(prepared.height()).isEqualTo(200);
            BufferedImage image = MealTestImages.decode(prepared.bytes());
            assertThat(isRed(image.getRGB(90, 10))).isTrue();
            assertThat(isRed(image.getRGB(10, 10))).isFalse();
        }
    }

    @Test
    void malformedExifIsIgnored() {
        byte[] upload = MealTestImages.withExifOrientation(MealTestImages.jpeg(40, 20), 99, true);

        assertPrepared(preparer.prepare(upload, "image/jpeg"), 40, 20);
        assertThat(JpegExifOrientation.read(Arrays.copyOf(upload, 30))).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"jpeg-garbage", "jpeg-truncated-header", "png-truncated", "webp-garbage", "png-too-many-pixels"})
    void unreadableImagesWithAValidSignatureAreRejectedWith400(String kind) {
        byte[] bytes;
        String mediaType;
        switch (kind) {
            case "jpeg-garbage" -> {
                bytes = new byte[2048];
                Arrays.fill(bytes, (byte) 0x41);
                bytes[0] = (byte) 0xFF;
                bytes[1] = (byte) 0xD8;
                bytes[2] = (byte) 0xFF;
                mediaType = "image/jpeg";
            }
            case "jpeg-truncated-header" -> {
                bytes = Arrays.copyOf(MealTestImages.jpeg(64, 64), 40);
                mediaType = "image/jpeg";
            }
            case "png-truncated" -> {
                byte[] png = MealTestImages.png(64, 64);
                bytes = Arrays.copyOf(png, png.length / 2);
                mediaType = "image/png";
            }
            case "webp-garbage" -> {
                bytes = Arrays.copyOf("RIFF\0\0\0\0WEBPVP8 garbage-garbage".getBytes(), 64);
                mediaType = "image/webp";
            }
            default -> {
                bytes = MealTestImages.pngClaiming(8000, 8000);
                mediaType = "image/png";
            }
        }
        byte[] upload = bytes;

        assertThatThrownBy(() -> preparer.prepare(upload, mediaType))
                .isInstanceOfSatisfying(MealRequestException.class, exception -> {
                    assertThat(exception.status()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(exception.field()).isEqualTo("image");
                    assertThat(exception.getMessage()).isEqualTo("Meal image could not be read.");
                });
    }

    private static void assertPrepared(MealImagePreparer.PreparedImage prepared, int width, int height) {
        assertThat(prepared.mediaType()).isEqualTo("image/jpeg");
        assertThat(prepared.width()).isEqualTo(width);
        assertThat(prepared.height()).isEqualTo(height);
        assertThat(Arrays.copyOf(prepared.bytes(), 3)).containsExactly(0xFF, 0xD8, 0xFF);
        BufferedImage decoded = MealTestImages.decode(prepared.bytes());
        assertThat(decoded.getWidth()).isEqualTo(width);
        assertThat(decoded.getHeight()).isEqualTo(height);
    }

    private static boolean isRed(int rgb) {
        int red = (rgb >> 16) & 0xFF;
        int blue = rgb & 0xFF;
        return red > 180 && blue < 80;
    }
}
