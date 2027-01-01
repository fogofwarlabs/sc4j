package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.IndexColorModel;
import java.awt.image.Raster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

/**
 * Decodes and encodes picture files with the image readers and writers of the JDK, in memory only.
 */
final class ImageFileUtils {
    private static final int OPAQUE = 0xFF000000;
    private static final int GREY_TO_RGB = 0x010101;
    private static final int ALPHA_SHIFT = 24;

    /**
     * Checks whether contents start with a signature.
     *
     * @param contents  the contents of a file
     * @param signature the signature
     * @return {@code true} if the contents start with the signature, {@code false} otherwise
     */
    static boolean startsWith(byte @NotNull [] contents, byte @NotNull [] signature) {
        return contents.length >= signature.length && Arrays.equals(contents, 0, signature.length, signature, 0, signature.length);
    }

    /**
     * Decodes a picture; its size is checked before its pixels are decoded.
     *
     * @param contents the contents of the file
     * @param format   the name of the format of the JDK's reader
     * @return the pixels as straight-alpha colours
     * @throws IOException if the contents cannot be decoded or the picture is too large
     */
    static @NotNull PixelStorage read(byte @NotNull [] contents, @NotNull String format) throws IOException {
        ImageReader reader = ImageIO.getImageReadersByFormatName(format).next();

        try (MemoryCacheImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(contents))) {
            reader.setInput(input, true, true);

            int width = reader.getWidth(0);
            int height = reader.getHeight(0);

            if (width > PictureCodecs.MAXIMUM_EXTENT || height > PictureCodecs.MAXIMUM_EXTENT) {
                throw Exceptions.newIOException("The picture of {0}x{1} pixels is larger than {2} pixels a side.", width, height,
                                                PictureCodecs.MAXIMUM_EXTENT);
            }

            return PixelStorage.ofRgba(width, height, readColors(reader.read(0)));
        } catch (RuntimeException exception) {
            // The readers of the JDK throw unchecked exceptions for some damaged files.
            throw Exceptions.newIOException(exception, "The {0} cannot be decoded: {1}", format, exception.getMessage());
        } finally {
            reader.dispose();
        }
    }

    /**
     * Encodes the first level of pixels.
     *
     * @param pixels the pixels
     * @param format the name of the format of the JDK's writer
     * @return the contents of the file
     * @throws IOException if the pixels cannot be read or encoded
     */
    static byte @NotNull [] write(@NotNull LayerStorage pixels, @NotNull String format) throws IOException {
        int width = pixels.getWidth();
        int height = pixels.getHeight();
        int[] colors = new int[Math.multiplyExact(width, height)];
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream contents = new ByteArrayOutputStream();

        pixels.readArgb(0, 0, 0, width, height, colors, 0);
        image.setRGB(0, 0, width, height, colors, 0, width);

        try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(contents)) {
            if (!ImageIO.write(image, format, output)) {
                throw Exceptions.newIOException("There is no writer for {0} pictures.", format);
            }
        }

        return contents.toByteArray();
    }

    /**
     * Returns the colours of an image. The grey of a greyscale image is taken as stored; the JDK would brighten it.
     */
    private static int @NotNull [] readColors(@NotNull BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        ColorModel model = image.getColorModel();

        if (model instanceof IndexColorModel || model.getColorSpace().getType() != ColorSpace.TYPE_GRAY) {
            return image.getRGB(0, 0, width, height, null, 0, width);
        }

        Raster raster = image.getRaster();
        int[] greys = raster.getSamples(0, 0, width, height, 0, (int[]) null);
        int[] alphas = raster.getNumBands() > 1 ? raster.getSamples(0, 0, width, height, 1, (int[]) null) : null;
        int shift = raster.getSampleModel().getSampleSize(0) - Byte.SIZE;
        int[] colors = new int[greys.length];

        for (int index = 0; index < colors.length; index++) {
            colors[index] = (alphas != null ? alphas[index] >>> shift << ALPHA_SHIFT : OPAQUE) | (greys[index] >>> shift) * GREY_TO_RGB;
        }

        return colors;
    }


    private ImageFileUtils() {
    }
}
