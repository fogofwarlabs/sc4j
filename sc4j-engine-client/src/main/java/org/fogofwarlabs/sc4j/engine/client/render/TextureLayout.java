package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;

/**
 * Holds how a device stores a texture of a spec ({@link GraphicsDevice#createLayout}): the format its data comes in, the format the device
 * stores, and the conversion from one to the other. A device stores a format it does not take natively in another one, such as decoded
 * blocks; the conversion grows the bytes. A layout makes no GPU calls and is used from any thread, so data is converted before it reaches the
 * device.
 */
public interface TextureLayout {
    /**
     * @return the spec the layout was made for
     */
    @NotNull TextureSpec getSpec();

    /**
     * @return the format the texel data comes in, the format of the spec
     * @implSpec Returns the format of {@link #getSpec()}.
     */
    default @NotNull TexelFormat getRequestedFormat() {
        return this.getSpec().getFormat();
    }

    /**
     * @return the format the device stores
     */
    @NotNull TexelFormat getStoredFormat();

    /**
     * @return {@code true} if the device stores another format than the requested one, {@code false} otherwise
     * @implSpec Compares {@link #getStoredFormat()} with {@link #getRequestedFormat()}.
     */
    default boolean isConverted() {
        return this.getStoredFormat() != this.getRequestedFormat();
    }

    /**
     * Returns the bytes the device stores for one level of one layer.
     *
     * @param level the level, from {@code 0} below the spec's level count
     * @return the bytes of the level in the stored format
     * @throws IndexOutOfBoundsException if the level is outside the levels
     * @implSpec Returns the stored format's {@link TexelFormat#getDataSize} of the level's size.
     */
    default long getStoredSize(int level) {
        TextureSpec spec = this.getSpec();

        return this.getStoredFormat().getDataSize(spec.getLevelWidth(level), spec.getLevelHeight(level));
    }

    /**
     * Returns the bytes the device stores for the whole texture: every level of every layer.
     *
     * @return the bytes of the texture in the stored format
     * @implSpec Sums {@link #getStoredSize(int)} over the spec's levels and multiplies it by the spec's layer count.
     */
    default long getStoredSize() {
        TextureSpec spec = this.getSpec();
        long bytes = 0;

        for (int level = 0; level < spec.getLevelCount(); level++) {
            bytes += this.getStoredSize(level);
        }

        return bytes * spec.getLayerCount();
    }


    /**
     * Converts the data of one level of one layer to the stored format.
     *
     * @param level     the level, from {@code 0} below the spec's level count
     * @param requested the level's texels in the requested format, from the segment's start
     * @param arena     the arena of the converted texels
     * @return the requested texels themselves when the layout is not converted, else the converted texels allocated in the arena
     * @throws IndexOutOfBoundsException if the level is outside the levels
     * @throws IllegalArgumentException  if the segment holds fewer bytes than the level needs
     * @implSpec Converts a rectangle of the level's size ({@link #convertRectangle}).
     */
    default @NotNull MemorySegment convert(int level, @NotNull MemorySegment requested, @NotNull Arena arena) {
        TextureSpec spec = this.getSpec();

        return this.convertRectangle(spec.getLevelWidth(level), spec.getLevelHeight(level), requested, arena);
    }

    /**
     * Converts the data of a rectangle to the stored format. A rectangle of a block-compressed format covers whole blocks.
     *
     * @param width     the width of the rectangle in texels
     * @param height    the height of the rectangle in texels
     * @param requested the rectangle's texels in the requested format, from the segment's start
     * @param arena     the arena of the converted texels
     * @return the requested texels themselves when the layout is not converted, else the converted texels allocated in the arena
     * @throws IllegalArgumentException if a dimension is negative or the segment holds fewer bytes than the rectangle needs
     */
    @NotNull MemorySegment convertRectangle(int width, int height, @NotNull MemorySegment requested, @NotNull Arena arena);
}
