package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.zip.CRC32;

/**
 * Tests that PNG and JPEG files are decoded to their colours, that broken and too large pictures are refused, and that a codec of another format
 * takes its place beside those of the engine.
 */
final class PictureCodecsTest {
    private static final int WIDTH = 37;
    private static final int HEIGHT = 23;

    private static final byte @NotNull [] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    private static final int PNG_HEADER_LENGTH = 13;
    private static final byte BIT_DEPTH = 8;
    private static final byte COLOR_WITH_ALPHA = 6;

    /**
     * Decodes files that start with its name to one green pixel.
     */
    private static final class GreenCodec implements PictureCodec {
        private static final @NotNull String NAME = "GREEN";

        @Override
        public @NotNull String getName() {
            return NAME;
        }

        @Override
        public boolean matches(byte @NotNull [] contents) {
            return new String(contents, StandardCharsets.UTF_8).startsWith(NAME);
        }

        @Override
        public @NotNull PixelStorage read(byte @NotNull [] contents) {
            return PixelStorage.ofRgba(1, 1, new int[]{0xFF00FF00});
        }
    }

    private static @NotNull BufferedImage createPicture(int imageType) {
        BufferedImage picture = new BufferedImage(WIDTH, HEIGHT, imageType);
        Random random = new Random(imageType);

        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                picture.setRGB(x, y, random.nextInt());
            }
        }

        return picture;
    }

    private static byte @NotNull [] encode(@NotNull BufferedImage picture, @NotNull String format) throws IOException {
        ByteArrayOutputStream contents = new ByteArrayOutputStream();

        Assertions.assertTrue(ImageIO.write(picture, format, contents));

        return contents.toByteArray();
    }

    /**
     * Writes the start of a PNG file without its pixels.
     */
    private static byte @NotNull [] createHeader(int width, int height) {
        ByteBuffer header = ByteBuffer.allocate(PNG_SIGNATURE.length + PNG_HEADER_LENGTH + 3 * Integer.BYTES);
        CRC32 checksum = new CRC32();

        header.put(PNG_SIGNATURE).putInt(PNG_HEADER_LENGTH).put("IHDR".getBytes(StandardCharsets.US_ASCII));
        header.putInt(width).putInt(height).put(new byte[]{BIT_DEPTH, COLOR_WITH_ALPHA, 0, 0, 0});
        checksum.update(header.array(), PNG_SIGNATURE.length + Integer.BYTES, Integer.BYTES + PNG_HEADER_LENGTH);
        header.putInt((int) checksum.getValue());

        return header.array();
    }

    private static int @NotNull [] readColors(byte @NotNull [] contents) throws IOException {
        PixelStorage picture = PictureCodecs.STANDARD.read(contents);
        int[] colors = new int[picture.getWidth() * picture.getHeight()];

        picture.readArgb(0, 0, 0, picture.getWidth(), picture.getHeight(), colors, 0);

        return colors;
    }

    private static void assertColors(byte @NotNull [] contents) throws IOException {
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(contents));

        Assertions.assertArrayEquals(decoded.getRGB(0, 0, WIDTH, HEIGHT, null, 0, WIDTH), readColors(contents));
    }


    @ParameterizedTest
    @ValueSource(ints = {BufferedImage.TYPE_INT_ARGB, BufferedImage.TYPE_INT_RGB, BufferedImage.TYPE_BYTE_INDEXED, BufferedImage.TYPE_BYTE_BINARY})
    void read_should_decode_a_png_with_colours_transparency_or_a_palette(int imageType) throws IOException {
        assertColors(encode(createPicture(imageType), "png"));
    }

    @Test
    void read_should_decode_a_jpeg() throws IOException {
        assertColors(encode(createPicture(BufferedImage.TYPE_INT_RGB), "jpg"));
    }

    @ParameterizedTest
    @ValueSource(ints = {BufferedImage.TYPE_BYTE_GRAY, BufferedImage.TYPE_USHORT_GRAY})
    void read_should_keep_the_stored_grey(int imageType) throws IOException {
        BufferedImage picture = new BufferedImage(2, 1, imageType);
        int shift = picture.getSampleModel().getSampleSize(0) - Byte.SIZE;

        picture.getRaster().setSample(0, 0, 0, 0x3C << shift);
        picture.getRaster().setSample(1, 0, 0, 0xC8 << shift);

        Assertions.assertArrayEquals(new int[]{0xFF3C3C3C, 0xFFC8C8C8}, readColors(encode(picture, "png")));
    }

    @Test
    void a_written_png_should_read_back_the_same() throws IOException {
        int[] colors = {0x00FF0000, 0x80FFFFFF, 0xFF123456, 0x01020304};

        Assertions.assertArrayEquals(colors, readColors(PngCodec.write(PixelStorage.ofRgba(2, 2, colors))));
    }

    @Test
    void read_should_refuse_a_picture_that_is_too_large() {
        IOException failure = Assertions.assertThrows(IOException.class, () -> readColors(createHeader(PictureCodecs.MAXIMUM_EXTENT + 1, 1)));

        Assertions.assertTrue(failure.getMessage().contains("larger than"), failure.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"png", "jpg"})
    void read_should_refuse_a_broken_file(@NotNull String format) throws IOException {
        byte[] contents = encode(createPicture(BufferedImage.TYPE_INT_RGB), format);

        Assertions.assertThrows(IOException.class, () -> readColors(Arrays.copyOf(contents, 40)));
    }

    @Test
    void read_should_refuse_a_file_of_another_format() {
        byte[] contents = "no picture".getBytes(StandardCharsets.UTF_8);

        Assertions.assertNull(PictureCodecs.STANDARD.findCodec(contents));
        Assertions.assertThrows(IOException.class, () -> readColors(contents));
    }

    @Test
    void the_first_codec_that_recognizes_a_file_should_decode_it() throws IOException {
        PictureCodecs codecs = new PictureCodecs(List.of(new PngCodec(), new GreenCodec()));

        Assertions.assertEquals(0xFF00FF00, codecs.read("GREEN picture".getBytes(StandardCharsets.UTF_8)).getValue(0, 0));
        Assertions.assertEquals(WIDTH, codecs.read(encode(createPicture(BufferedImage.TYPE_INT_RGB), "png")).getWidth());
    }
}
