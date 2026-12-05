package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds how a texture is sampled: the filter when it is drawn smaller and larger than its texels and the wrap outside its coordinates. Textures
 * have one level (no mipmaps).
 */
public final class TextureSampling {
    /**
     * Nearest texels, clamped: indexed images, lookup tables and pixel-exact targets.
     */
    public static final @NotNull TextureSampling NEAREST = new TextureSampling(TextureFilter.NEAREST, TextureFilter.NEAREST, TextureWrap.CLAMP);
    /**
     * Linear blends, clamped: distance fields and scaled targets.
     */
    public static final @NotNull TextureSampling LINEAR = new TextureSampling(TextureFilter.LINEAR, TextureFilter.LINEAR, TextureWrap.CLAMP);
    /**
     * Linear when drawn smaller, nearest when drawn larger, clamped: the pictures of the interface ({@link Canvas#uploadTexture}).
     */
    public static final @NotNull TextureSampling PICTURE = new TextureSampling(TextureFilter.LINEAR, TextureFilter.NEAREST, TextureWrap.CLAMP);

    /**
     * Creates a {@link TextureSampling} instance.
     *
     * @param minification  the filter when the texture is drawn smaller than its texels
     * @param magnification the filter when the texture is drawn larger than its texels
     * @param wrap          the wrap outside the texture coordinates
     * @return the created {@link TextureSampling} instance
     */
    public static @NotNull TextureSampling of(@NotNull TextureFilter minification, @NotNull TextureFilter magnification, @NotNull TextureWrap wrap) {
        return new TextureSampling(minification, magnification, wrap);
    }

    private final @NotNull TextureFilter minification;
    private final @NotNull TextureFilter magnification;
    private final @NotNull TextureWrap wrap;

    private TextureSampling(@NotNull TextureFilter minification, @NotNull TextureFilter magnification, @NotNull TextureWrap wrap) {
        this.minification  = minification;
        this.magnification = magnification;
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
     * @return the wrap outside the texture coordinates
     */
    public @NotNull TextureWrap getWrap() {
        return this.wrap;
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
               this.magnification == sampling.magnification && this.wrap == sampling.wrap;
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Combines the filters and the wrap, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        return (this.minification.ordinal() * TextureFilter.values().length + this.magnification.ordinal()) * TextureWrap.values().length +
               this.wrap.ordinal();
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the minification filter, the magnification filter and the wrap, separated by {@code /}.
     */
    @Override
    public @NotNull String toString() {
        return this.minification + "/" + this.magnification + "/" + this.wrap;
    }
}
