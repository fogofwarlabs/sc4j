package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Swizzle;
import org.fogofwarlabs.sc4j.engine.resource.texel.TexelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Describes a texture or texture array for a device to lay out ({@link GraphicsDevice#createLayout}): the size of level {@code 0}, the texel
 * format the data comes in, the number of mip levels, the number of layers and the swizzle its samplers apply. Specs are equal when all of these
 * are equal.
 */
public final class TextureSpec {
    /**
     * Creates a {@link TextureSpec} instance of one level, one layer and the identity swizzle.
     *
     * @param width  the width of level {@code 0} in texels
     * @param height the height of level {@code 0} in texels
     * @param format the format of the texel data
     * @return the created {@link TextureSpec} instance
     * @throws IllegalArgumentException if a dimension is not positive
     */
    public static @NotNull TextureSpec of(int width, int height, @NotNull TexelFormat format) {
        if (width <= 0 || height <= 0) {
            throw Exceptions.newIllegalArgumentException("A texture of {0} by {1} is not positive.", width, height);
        }

        return new TextureSpec(width, height, format, 1, 1, Swizzle.IDENTITY);
    }


    private final int width;
    private final int height;
    private final @NotNull TexelFormat format;

    private final int levelCount;
    private final int layerCount;
    private final @NotNull Swizzle swizzle;

    private TextureSpec(int width, int height, @NotNull TexelFormat format, int levelCount, int layerCount, @NotNull Swizzle swizzle) {
        this.width  = width;
        this.height = height;
        this.format = format;

        this.levelCount = levelCount;
        this.layerCount = layerCount;
        this.swizzle    = swizzle;
    }

    /**
     * @return the width of level {@code 0} in texels
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the height of level {@code 0} in texels
     */
    public int getHeight() {
        return this.height;
    }

    /**
     * @return the format of the texel data
     */
    public @NotNull TexelFormat getFormat() {
        return this.format;
    }

    /**
     * @return the number of mip levels, at least {@code 1}
     */
    public int getLevelCount() {
        return this.levelCount;
    }

    /**
     * @return the number of layers, {@code 1} for a texture
     */
    public int getLayerCount() {
        return this.layerCount;
    }

    /**
     * @return the mapping of stored channels to the channels a sampler reads
     */
    public @NotNull Swizzle getSwizzle() {
        return this.swizzle;
    }

    /**
     * Returns the width of a mip level.
     *
     * @param level the level, from {@code 0} below {@link #getLevelCount()}
     * @return the width halved {@code level} times, at least {@code 1}
     * @throws IndexOutOfBoundsException if the level is outside the levels
     */
    public int getLevelWidth(int level) {
        this.requireLevel(level);

        return TexelFormat.getLevelExtent(this.width, level);
    }

    /**
     * Returns the height of a mip level.
     *
     * @param level the level, from {@code 0} below {@link #getLevelCount()}
     * @return the height halved {@code level} times, at least {@code 1}
     * @throws IndexOutOfBoundsException if the level is outside the levels
     */
    public int getLevelHeight(int level) {
        this.requireLevel(level);

        return TexelFormat.getLevelExtent(this.height, level);
    }


    /**
     * Creates a {@link TextureSpec} instance like this one with a number of mip levels, whose data is given level by level.
     *
     * @param levelCount the number of levels, from {@code 1} to the levels that halve the larger dimension down to {@code 1}
     * @return the created {@link TextureSpec} instance
     * @throws IllegalArgumentException if the level count is outside the levels of the size
     */
    public @NotNull TextureSpec withLevels(int levelCount) {
        int maximumLevelCount = Integer.SIZE - Integer.numberOfLeadingZeros(Math.max(this.width, this.height));

        if (levelCount < 1 || levelCount > maximumLevelCount) {
            throw Exceptions.newIllegalArgumentException("A texture of {0} by {1} has 1 to {2} levels, not {3}.", this.width, this.height,
                                                         maximumLevelCount, levelCount);
        }

        return new TextureSpec(this.width, this.height, this.format, levelCount, this.layerCount, this.swizzle);
    }

    /**
     * Creates a {@link TextureSpec} instance like this one with a number of layers, for a texture array.
     *
     * @param layerCount the number of layers, at least {@code 1}
     * @return the created {@link TextureSpec} instance
     * @throws IllegalArgumentException if the layer count is not positive
     */
    public @NotNull TextureSpec withLayers(int layerCount) {
        if (layerCount < 1) {
            throw Exceptions.newIllegalArgumentException("A texture array has at least one layer, not {0}.", layerCount);
        }

        return new TextureSpec(this.width, this.height, this.format, this.levelCount, layerCount, this.swizzle);
    }

    /**
     * Creates a {@link TextureSpec} instance like this one whose samplers apply a swizzle.
     *
     * @param swizzle the mapping of stored channels to the channels a sampler reads
     * @return the created {@link TextureSpec} instance
     */
    public @NotNull TextureSpec withSwizzle(@NotNull Swizzle swizzle) {
        return new TextureSpec(this.width, this.height, this.format, this.levelCount, this.layerCount, swizzle);
    }

    private void requireLevel(int level) {
        if (level < 0 || level >= this.levelCount) {
            throw Exceptions.newIndexOutOfBoundsException("Level {0} is outside {1} levels.", level, this.levelCount);
        }
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two specs are equal when their sizes, formats, level and layer counts and swizzles are equal.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof TextureSpec spec && this.width == spec.width && this.height == spec.height && this.format == spec.format &&
               this.levelCount == spec.levelCount && this.layerCount == spec.layerCount && this.swizzle.equals(spec.swizzle);
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Combines the size, the format, the level and layer counts and the swizzle, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        return Objects.hash(this.width, this.height, this.format, this.levelCount, this.layerCount, this.swizzle);
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the size, the format, the level and layer counts and the swizzle.
     */
    @Override
    public @NotNull String toString() {
        return this.width + "x" + this.height + " " + this.format + ", " + this.levelCount + " levels, " + this.layerCount + " layers, " +
               this.swizzle;
    }
}
