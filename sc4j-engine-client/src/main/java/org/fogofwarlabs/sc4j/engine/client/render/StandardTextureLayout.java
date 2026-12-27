package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelDecoder;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;

/**
 * Stores a texture in its requested format, or a block-compressed format decoded ({@link TexelDecoder#getDecodedFormat}): the layout of the
 * engine's devices ({@link GraphicsDevice#createLayout}). Converting decodes the blocks on the CPU.
 */
public class StandardTextureLayout implements TextureLayout {
    /**
     * Creates a {@link StandardTextureLayout} instance for a device: the requested format when the device takes it natively, else the decoded
     * format of a block-compressed format when the device takes that one natively.
     *
     * @param spec         the spec
     * @param capabilities the limits of the device
     * @return the created {@link StandardTextureLayout} instance
     * @throws IllegalArgumentException if the size or the layer count is above the device's limits, or the device stores neither format
     */
    public static @NotNull StandardTextureLayout of(@NotNull TextureSpec spec, @NotNull GraphicsCapabilities capabilities) {
        int maximumSize = capabilities.getMaximumTextureSize();

        if (spec.getWidth() > maximumSize || spec.getHeight() > maximumSize) {
            throw Exceptions.newIllegalArgumentException("A texture of {0} by {1} is outside 1 to {2}.", spec.getWidth(), spec.getHeight(),
                                                         maximumSize);
        }

        if (spec.getLayerCount() > capabilities.getMaximumArrayLayers()) {
            throw Exceptions.newIllegalArgumentException("A texture array has at most {0} layers, not {1}.", capabilities.getMaximumArrayLayers(),
                                                         spec.getLayerCount());
        }

        TexelFormat requested = spec.getFormat();

        if (capabilities.isNative(requested)) {
            return new StandardTextureLayout(spec, requested);
        }

        if (requested.isCompressed() && capabilities.isNative(TexelDecoder.getDecodedFormat(requested))) {
            return new StandardTextureLayout(spec, TexelDecoder.getDecodedFormat(requested));
        }

        throw Exceptions.newIllegalArgumentException("The device stores no {0} textures.", requested);
    }


    private final @NotNull TextureSpec spec;
    private final @NotNull TexelFormat storedFormat;

    /**
     * Creates a {@link StandardTextureLayout} instance.
     *
     * @param spec         the spec
     * @param storedFormat the format the device stores: the spec's format, or its decoded format when it is block-compressed
     * @throws IllegalArgumentException if the stored format is neither
     */
    public StandardTextureLayout(@NotNull TextureSpec spec, @NotNull TexelFormat storedFormat) {
        TexelFormat requested = spec.getFormat();

        if (storedFormat != requested && (!requested.isCompressed() || TexelDecoder.getDecodedFormat(requested) != storedFormat)) {
            throw Exceptions.newIllegalArgumentException("{0} texels are not stored as {1}.", requested, storedFormat);
        }

        this.spec         = spec;
        this.storedFormat = storedFormat;
    }

    /**
     * @return the spec the layout was made for
     */
    @Override
    public @NotNull TextureSpec getSpec() {
        return this.spec;
    }

    /**
     * @return the format the device stores
     */
    @Override
    public @NotNull TexelFormat getStoredFormat() {
        return this.storedFormat;
    }


    /**
     * Converts the data of a rectangle to the stored format. A rectangle of a block-compressed format covers whole blocks.
     * <p>
     * A converted layout decodes the blocks ({@link TexelDecoder#decode}).
     *
     * @param width     the width of the rectangle in texels
     * @param height    the height of the rectangle in texels
     * @param requested the rectangle's texels in the requested format, from the segment's start
     * @param arena     the arena of the converted texels
     * @return the requested texels themselves when the layout is not converted, else the converted texels allocated in the arena
     * @throws IllegalArgumentException if a dimension is negative or the segment holds fewer bytes than the rectangle needs
     */
    @Override
    public @NotNull MemorySegment convertRectangle(int width, int height, @NotNull MemorySegment requested, @NotNull Arena arena) {
        TexelFormat requestedFormat = this.spec.getFormat();
        long size = requestedFormat.getDataSize(width, height);

        if (requested.byteSize() < size) {
            throw Exceptions.newIllegalArgumentException("{0} texels of {1} by {2} need {3} bytes, not {4}.", requestedFormat, width, height, size,
                                                         requested.byteSize());
        }

        if (this.storedFormat == requestedFormat) {
            return requested;
        }

        MemorySegment stored = arena.allocate(this.storedFormat.getDataSize(width, height));

        TexelDecoder.decode(requestedFormat, width, height, requested, stored);

        return stored;
    }


    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the spec and the stored format.
     */
    @Override
    public @NotNull String toString() {
        return this.spec + " stored as " + this.storedFormat;
    }
}
