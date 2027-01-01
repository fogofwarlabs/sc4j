package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Decodes JPEG files; the pixels are opaque.
 */
public final class JpegCodec implements PictureCodec {
    private static final @NotNull String NAME = "JPEG";
    private static final byte @NotNull [] SIGNATURE = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

    /**
     * Creates a {@link JpegCodec} instance.
     */
    public JpegCodec() {
    }

    /**
     * @return {@code JPEG}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }


    /**
     * Tests whether contents start like a file of the format; the contents may still be damaged.
     *
     * @param contents the contents of the file
     * @return {@code true} if the contents start with the JPEG signature, {@code false} otherwise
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
