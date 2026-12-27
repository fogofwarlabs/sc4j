package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSampling;
import org.fogofwarlabs.sc4j.engine.client.render.TextureSpec;
import org.fogofwarlabs.sc4j.engine.resource.graphics.LayerStorage;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SheetLayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Holds how the layers of a sprite sheet become textures: their sampling and the most mip levels uploaded of the levels the data gives. Options
 * are equal when their sampling and level limit are equal.
 */
public final class SheetTextureOptions {
    private static final int ALL_LEVELS = Integer.MAX_VALUE;

    /**
     * Creates a {@link SheetTextureOptions} instance that uploads every level the data gives.
     *
     * @param sampling the sampling of the textures
     * @return the created {@link SheetTextureOptions} instance
     */
    public static @NotNull SheetTextureOptions of(@NotNull TextureSampling sampling) {
        return new SheetTextureOptions(sampling, ALL_LEVELS);
    }


    private final @NotNull TextureSampling sampling;
    private final int maximumLevels;

    private SheetTextureOptions(@NotNull TextureSampling sampling, int maximumLevels) {
        this.sampling      = sampling;
        this.maximumLevels = maximumLevels;
    }

    /**
     * @return the sampling of the textures
     */
    public @NotNull TextureSampling getSampling() {
        return this.sampling;
    }

    /**
     * @return the most levels uploaded, {@link Integer#MAX_VALUE} for every level the data gives
     */
    public int getMaximumLevels() {
        return this.maximumLevels;
    }


    /**
     * Creates a {@link SheetTextureOptions} instance like this one that uploads at most a number of levels.
     *
     * @param levelCount the most levels, {@code 1} for level {@code 0} only
     * @return the created {@link SheetTextureOptions} instance
     * @throws IllegalArgumentException if the count is less than {@code 1}
     */
    public @NotNull SheetTextureOptions withMaximumLevels(int levelCount) {
        if (levelCount < 1) {
            throw Exceptions.newIllegalArgumentException("A texture uploads at least one level, not {0}.", levelCount);
        }

        return new SheetTextureOptions(this.sampling, levelCount);
    }

    /**
     * Returns the number of levels uploaded of a storage.
     *
     * @param storage the storage of a layer
     * @return the storage's levels, at most {@link #getMaximumLevels()}
     */
    public int getLevelCount(@NotNull LayerStorage storage) {
        return Math.min(storage.getLevelCount(), this.maximumLevels);
    }

    /**
     * Creates a {@link TextureSpec} instance of the texture of a layer: the size and format of its storage, the levels uploaded
     * ({@link #getLevelCount}) and the layer's swizzle.
     *
     * @param layer the layer
     * @return the created {@link TextureSpec} instance
     */
    public @NotNull TextureSpec createSpec(@NotNull SheetLayer layer) {
        LayerStorage storage = layer.getStorage();

        return TextureSpec.of(storage.getWidth(), storage.getHeight(), storage.getTexelFormat())
                          .withLevels(this.getLevelCount(storage))
                          .withSwizzle(layer.getSwizzle());
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two options are equal when their samplings and level limits are equal.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof SheetTextureOptions options && this.sampling.equals(options.sampling) && this.maximumLevels == options.maximumLevels;
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Combines the sampling and the level limit, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        return Objects.hash(this.sampling, this.maximumLevels);
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the sampling and the level limit.
     */
    @Override
    public @NotNull String toString() {
        return this.sampling + (this.maximumLevels == ALL_LEVELS ? ", all levels" : ", at most " + this.maximumLevels + " levels");
    }
}
