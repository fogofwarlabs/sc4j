package org.fogofwarlabs.sc4j.engine.client.render;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds how drawn colors combine with the colors already in a target: {@code source * sourceFactor + destination * destinationFactor}, with
 * separate factors for the color channels and for alpha, or no blending ({@link #REPLACE}).
 */
public final class BlendMode {
    /**
     * No blending: the drawn color replaces the present one.
     */
    public static final @NotNull BlendMode REPLACE = new BlendMode(false, BlendFactor.ONE, BlendFactor.ZERO, BlendFactor.ONE, BlendFactor.ZERO);
    /**
     * Straight alpha over the present color, alpha included.
     */
    public static final @NotNull BlendMode ALPHA = of(BlendFactor.SOURCE_ALPHA, BlendFactor.ONE_MINUS_SOURCE_ALPHA);
    /**
     * Straight alpha over the present color, with the alpha accumulating as coverage, so that a transparent target ends up holding
     * premultiplied color: the blending of the canvases.
     */
    public static final @NotNull BlendMode ALPHA_COVERAGE = separate(BlendFactor.SOURCE_ALPHA, BlendFactor.ONE_MINUS_SOURCE_ALPHA,
                                                                     BlendFactor.ONE, BlendFactor.ONE_MINUS_SOURCE_ALPHA);
    /**
     * Premultiplied alpha over the present color, for example to compose a layer drawn with {@link #ALPHA_COVERAGE}.
     */
    public static final @NotNull BlendMode PREMULTIPLIED = of(BlendFactor.ONE, BlendFactor.ONE_MINUS_SOURCE_ALPHA);
    /**
     * The present color multiplied by the drawn color, for example a darkening layer.
     */
    public static final @NotNull BlendMode MULTIPLY = of(BlendFactor.ZERO, BlendFactor.SOURCE_COLOR);

    /**
     * Creates a {@link BlendMode} instance with the same factors for color and alpha.
     *
     * @param source      the factor of the drawn color
     * @param destination the factor of the present color
     * @return the created {@link BlendMode} instance
     */
    public static @NotNull BlendMode of(@NotNull BlendFactor source, @NotNull BlendFactor destination) {
        return new BlendMode(true, source, destination, source, destination);
    }

    /**
     * Creates a {@link BlendMode} instance with separate factors for color and alpha.
     *
     * @param sourceColor      the factor of the drawn color channels
     * @param destinationColor the factor of the present color channels
     * @param sourceAlpha      the factor of the drawn alpha
     * @param destinationAlpha the factor of the present alpha
     * @return the created {@link BlendMode} instance
     */
    public static @NotNull BlendMode separate(@NotNull BlendFactor sourceColor, @NotNull BlendFactor destinationColor,
                                              @NotNull BlendFactor sourceAlpha, @NotNull BlendFactor destinationAlpha) {
        return new BlendMode(true, sourceColor, destinationColor, sourceAlpha, destinationAlpha);
    }

    private final boolean enabled;

    private final @NotNull BlendFactor sourceColor;
    private final @NotNull BlendFactor destinationColor;

    private final @NotNull BlendFactor sourceAlpha;
    private final @NotNull BlendFactor destinationAlpha;

    private BlendMode(boolean enabled,
                      @NotNull BlendFactor sourceColor, @NotNull BlendFactor destinationColor,
                      @NotNull BlendFactor sourceAlpha, @NotNull BlendFactor destinationAlpha) {
        this.enabled = enabled;

        this.sourceColor      = sourceColor;
        this.destinationColor = destinationColor;

        this.sourceAlpha      = sourceAlpha;
        this.destinationAlpha = destinationAlpha;
    }

    /**
     * @return {@code true} if drawn colors blend with the present ones, {@code false} if they replace them
     */
    public boolean isEnabled() {
        return this.enabled;
    }

    /**
     * @return the factor of the drawn color channels
     */
    public @NotNull BlendFactor getSourceColor() {
        return this.sourceColor;
    }

    /**
     * @return the factor of the present color channels
     */
    public @NotNull BlendFactor getDestinationColor() {
        return this.destinationColor;
    }

    /**
     * @return the factor of the drawn alpha
     */
    public @NotNull BlendFactor getSourceAlpha() {
        return this.sourceAlpha;
    }

    /**
     * @return the factor of the present alpha
     */
    public @NotNull BlendFactor getDestinationAlpha() {
        return this.destinationAlpha;
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two modes are equal when both blend or both replace and their four factors are equal.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof BlendMode mode && this.enabled == mode.enabled &&
               this.sourceColor == mode.sourceColor && this.destinationColor == mode.destinationColor &&
               this.sourceAlpha == mode.sourceAlpha && this.destinationAlpha == mode.destinationAlpha;
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Combines the enabled flag and the four factors, consistent with {@link #equals(Object)}.
     */
    @Override
    public int hashCode() {
        int hash = Boolean.hashCode(this.enabled);

        hash = hash * BlendFactor.values().length + this.sourceColor.ordinal();
        hash = hash * BlendFactor.values().length + this.destinationColor.ordinal();
        hash = hash * BlendFactor.values().length + this.sourceAlpha.ordinal();

        return hash * BlendFactor.values().length + this.destinationAlpha.ordinal();
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns {@code BlendMode[replace]} for {@link #REPLACE}, else the four factors in brackets.
     */
    @Override
    public @NotNull String toString() {
        if (!this.enabled) {
            return "BlendMode[replace]";
        }

        return "BlendMode[" + this.sourceColor + ", " + this.destinationColor + ", " + this.sourceAlpha + ", " + this.destinationAlpha + "]";
    }
}
