package com.repocare.backend.meal;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Decodes an uploaded meal image and produces the copy sent to the vision provider (MA-2, MA-3): EXIF orientation
 * applied, long edge at most {@value #MAX_LONG_EDGE} px, JPEG. The provider's 5 MB per-image limit applies to the
 * base64 data, so the encoded copy is kept at or below {@value #MAX_PROVIDER_BYTES} bytes (base64 5,000,000). The
 * stored image is always the original upload.
 *
 * <p>Decompression bombs: the header size is checked before decoding ({@value #MAX_PIXELS} pixels at most), and the
 * decoder subsamples rows and columns so the decoded raster is never much larger than the target size.
 */
@Component
class MealImagePreparer {

    static final int MAX_LONG_EDGE = 1568;
    static final long MAX_PIXELS = 50_000_000L;
    static final int MAX_PROVIDER_BYTES = 3_750_000;
    static final String PROVIDER_MEDIA_TYPE = "image/jpeg";

    private static final float[] JPEG_QUALITIES = {0.85f, 0.7f, 0.5f};

    static {
        // Registers the WebP reader from the application class path (Spring Boot nested jars included).
        ImageIO.scanForPlugins();
    }

    record PreparedImage(byte[] bytes, String mediaType, int width, int height) {
    }

    PreparedImage prepare(byte[] original, String mediaType) {
        BufferedImage decoded = decode(original, mediaType);
        int orientation = "image/jpeg".equals(mediaType) ? JpegExifOrientation.read(original) : 1;
        BufferedImage normalized = orientAndScale(decoded, orientation);
        for (float quality : JPEG_QUALITIES) {
            byte[] jpeg = encodeJpeg(normalized, quality);
            if (jpeg.length <= MAX_PROVIDER_BYTES) {
                return new PreparedImage(jpeg, PROVIDER_MEDIA_TYPE, normalized.getWidth(), normalized.getHeight());
            }
        }
        throw unreadable();
    }

    private BufferedImage decode(byte[] bytes, String mediaType) {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByMIMEType(mediaType);
        if (!readers.hasNext()) {
            throw unreadable();
        }
        ImageReader reader = readers.next();
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            reader.setInput(input, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            if (width <= 0 || height <= 0 || (long) width * height > MAX_PIXELS) {
                throw unreadable();
            }
            ImageReadParam param = reader.getDefaultReadParam();
            int step = Math.max(1, Math.max(width, height) / MAX_LONG_EDGE);
            if (step > 1) {
                param.setSourceSubsampling(step, step, 0, 0);
            }
            BufferedImage image = reader.read(0, param);
            if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) {
                throw unreadable();
            }
            return image;
        } catch (MealRequestException exception) {
            throw exception;
        } catch (IOException | RuntimeException exception) {
            // Decoders throw a variety of runtime exceptions on corrupt input; none of them is the client's concern.
            throw unreadable();
        } finally {
            reader.dispose();
        }
    }

    private BufferedImage orientAndScale(BufferedImage source, int orientation) {
        int width = source.getWidth();
        int height = source.getHeight();
        boolean swapsAxes = orientation >= 5 && orientation <= 8;
        int orientedWidth = swapsAxes ? height : width;
        int orientedHeight = swapsAxes ? width : height;
        double scale = Math.min(1.0, (double) MAX_LONG_EDGE / Math.max(orientedWidth, orientedHeight));
        int targetWidth = Math.max(1, (int) Math.round(orientedWidth * scale));
        int targetHeight = Math.max(1, (int) Math.round(orientedHeight * scale));

        AffineTransform transform = AffineTransform.getScaleInstance(
                (double) targetWidth / orientedWidth, (double) targetHeight / orientedHeight);
        transform.concatenate(orientationTransform(orientation, width, height));

        // TYPE_INT_RGB on white: JPEG has no alpha, and transparent PNG/WebP areas would otherwise turn black.
        BufferedImage target = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, targetWidth, targetHeight);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, transform, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    /** Maps source pixel coordinates to the upright image for EXIF orientations 1-8. */
    private static AffineTransform orientationTransform(int orientation, int width, int height) {
        return switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, width, 0);
            case 3 -> new AffineTransform(-1, 0, 0, -1, width, height);
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, height);
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
            case 6 -> new AffineTransform(0, 1, -1, 0, height, 0);
            case 7 -> new AffineTransform(0, -1, -1, 0, height, width);
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, width);
            default -> new AffineTransform();
        };
    }

    private static byte[] encodeJpeg(BufferedImage image, float quality) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(output);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException exception) {
            throw new IllegalStateException("Meal image could not be encoded.", exception);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    private static MealRequestException unreadable() {
        return new MealRequestException(HttpStatus.BAD_REQUEST, "image", "Meal image could not be read.");
    }
}
