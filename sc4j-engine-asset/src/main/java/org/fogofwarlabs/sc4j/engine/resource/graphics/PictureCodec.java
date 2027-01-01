package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Decodes the picture files of one format into pixels. The engine has {@link PngCodec} and {@link JpegCodec}; a mod that reads a format of its own
 * adds a codec to its {@link PictureCodecs}.
 */
public interface PictureCodec {
    /**
     * @return the name of the format for people, such as {@code PNG}
     */
    @NotNull String getName();


    /**
     * Tests whether contents start like a file of the format; the contents may still be damaged.
     *
     * @param contents the contents of the file
     * @return {@code true} if the contents start like a file of the format, {@code false} otherwise
     */
    boolean matches(byte @NotNull [] contents);

    /**
     * Decodes a picture.
     *
     * @param contents the contents of the file
     * @return the pixels as straight-alpha colours
     * @throws IOException if the contents cannot be decoded or the picture is larger than {@link PictureCodecs#MAXIMUM_EXTENT} pixels a side
     */
    @NotNull PixelStorage read(byte @NotNull [] contents) throws IOException;
}
