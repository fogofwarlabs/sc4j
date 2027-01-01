package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Decodes and encodes PNG files. A greyscale picture gives its grey as stored for red, green and blue.
 */
public final class PngCodec implements PictureCodec {
    private static final @NotNull String NAME = "PNG";
    private static final byte @NotNull [] SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    /**
     * Encodes pixels as a PNG file.
     *
     * @param pixels the pixels, whose first level is written
     * @return the contents of the file
     * @throws IOException if the pixels cannot be read or encoded
     */
    public static byte @NotNull [] write(@NotNull LayerStorage pixels) throws IOException {
        return ImageFileUtils.write(pixels, NAME);
    }


    /**
     * Creates a {@link PngCodec} instance.
     */
    public PngCodec() {
    }

    /**
     * @return {@code PNG}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }


    /**
     * Tests whether contents start like a file of the format; the contents may still be damaged.
     *
     * @param contents the contents of the file
     * @return {@code true} if the contents start with the PNG signature, {@code false} otherwise
     */
    @Override
    public boolean matches(byte @NotNull [] contents) {
        return ImageFileUtils.startsWith(contents, SIGNATURE);
    }

    /**
     * Decodes a picture.
     *
     * @param contents the contents of the file
     * @return the pixels as straight-alpha colours
     * @throws IOException if the contents cannot be decoded or the picture is larger than {@link PictureCodecs#MAXIMUM_EXTENT} pixels a side
     */
    @Override
    public @NotNull PixelStorage read(byte @NotNull [] contents) throws IOException {
        return ImageFileUtils.read(contents, NAME);
    }
}
