package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds how a texture is sampled: the filter when it is drawn smaller and larger than its texels, the filter between its mip levels and the
 * wrap outside its coordinates. A texture of one level, or with {@link MipFilter#NONE}, samples level {@code 0} only.
 */
public final class TextureSampling {
    /**
     * Nearest texels, clamped.
     */
    public static final @NotNull TextureSampling NEAREST = of(TextureFilter.NEAREST, TextureFilter.NEAREST, TextureWrap.CLAMP);
    /**
     * Linear blends, clamped.
     */
    public static final @NotNull TextureSampling LINEAR = of(TextureFilter.LINEAR, TextureFilter.LINEAR, TextureWrap.CLAMP);
    /**
     * Linear when drawn smaller, nearest when drawn larger, clamped: enlarged pictures keep their pixels sharp.
     */
    public static final @NotNull TextureSampling PICTURE = of(TextureFilter.LINEAR, TextureFilter.NEAREST, TextureWrap.CLAMP);

    /**
     * Creates a {@link TextureSampling} instance.
     *
     * @param minification  the filter when the texture is drawn smaller than its texels
     * @param magnification the filter when the texture is drawn larger than its texels
     * @param wrap          the wrap outside the texture coordinates
     * @return the created {@link TextureSampling} instance
     */
    public static @NotNull TextureSampling of(@NotNull TextureFilter minification, @NotNull TextureFilter magnification, @NotNull TextureWrap wrap) {
        return new TextureSampling(minification, magnification, MipFilter.NONE, wrap);
    }

    private final @NotNull TextureFilter minification;
    private final @NotNull TextureFilter magnification;
    private final @NotNull MipFilter mipFilter;
    private final @NotNull TextureWrap wrap;

    private TextureSampling(@NotNull TextureFilter minification, @NotNull TextureFilter magnification, @NotNull MipFilter mipFilter,
                            @NotNull TextureWrap wrap) {
        this.minification  = minification;
        this.magnification = magnification;
        this.mipFilter     = mipFilter;
        this.wrap          = wrap;
    }

    /**
     * @return the filter when the texture is drawn smaller than its texels
     */
    public @NotNull TextureFilter getMinification() {
        return this.minification;
    }

    /**
     * @return the filter when the texture is drawn larger than its texels
     */
    public @NotNull TextureFilter getMagnification() {
        return this.magnification;
    }

    /**
     * @return the filter between the mip levels when the texture is drawn smaller than its texels
     */
    public @NotNull MipFilter getMipFilter() {
        return this.mipFilter;
    }

    /**
     * @return the wrap outside the texture coordinates
     */
    public @NotNull TextureWrap getWrap() {
        return this.wrap;
    }


    /**
     * Creates a {@link TextureSampling} instance like this one with a filter between the mip levels.
     *
     * @param mipFilter the filter between the mip levels when the texture is drawn smaller than its texels
     * @return the created {@link TextureSampling} instance
     */
    public @NotNull TextureSampling withMipFilter(@NotNull MipFilter mipFilter) {
        return new TextureSampling(this.minification, this.magnification, mipFilter, this.wrap);
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two samplings are equal when their filters and wrap are equal.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof TextureSampling sampling && this.minification == sampling.minification &&
               this.magnification == sampling.magnification && this.mipFilter == sampling.mipFilter && this.wrap == sampling.wrap;
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Combines the filters and the wrap, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        return ((this.minification.ordinal() * TextureFilter.values().length + this.magnification.ordinal()) * MipFilter.values().length +
                this.mipFilter.ordinal()) * TextureWrap.values().length + this.wrap.ordinal();
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the minification filter, the magnification filter, the mip filter and the wrap, separated by {@code /}.
     */
    @Override
    public @NotNull String toString() {
        return this.minification + "/" + this.magnification + "/" + this.mipFilter + "/" + this.wrap;
    }
}
