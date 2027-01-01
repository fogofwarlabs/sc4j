package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Holds picture codecs in their order: the first codec that recognizes the contents of a file decodes it. The name of the file is not looked at.
 */
public final class PictureCodecs {
    /**
     * The largest width and height of a picture in pixels.
     */
    public static final int MAXIMUM_EXTENT = 1 << 14;

    /**
     * The codecs of the engine: PNG and JPEG.
     */
    public static final @NotNull PictureCodecs STANDARD = new PictureCodecs(List.of(new PngCodec(), new JpegCodec()));

    private final @NotNull List<@NotNull PictureCodec> codecs;

    /**
     * Creates a {@link PictureCodecs} instance.
     *
     * @param codecs the codecs in their order, copied
     */
    public PictureCodecs(@NotNull List<@NotNull PictureCodec> codecs) {
        this.codecs = List.copyOf(codecs);
    }

    /**
     * @return the codecs in their order
     */
    public @NotNull List<@NotNull PictureCodec> getCodecs() {
        return this.codecs;
    }

    /**
     * Finds the codec of a file.
     *
     * @param contents the contents of the file
     * @return the first codec that recognizes the contents, or {@code null} if none does
     */
    public @Nullable PictureCodec findCodec(byte @NotNull [] contents) {
        for (PictureCodec codec : this.codecs) {
            if (codec.matches(contents)) {
                return codec;
            }
        }

        return null;
    }


    /**
     * Decodes a picture with the first codec that recognizes it.
     *
     * @param contents the contents of the file
     * @return the pixels as straight-alpha colours
     * @throws IOException if no codec recognizes the contents or the picture cannot be decoded
     */
    public @NotNull PixelStorage read(byte @NotNull [] contents) throws IOException {
        PictureCodec codec = this.findCodec(contents);

        if (codec == null) {
            throw Exceptions.newIOException("The file is no picture of the formats {0}.", this.codecs.stream().map(PictureCodec::getName).toList());
        }

        return codec.read(contents);
    }
}
