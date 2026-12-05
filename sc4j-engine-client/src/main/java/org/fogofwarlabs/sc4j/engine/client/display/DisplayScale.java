package org.fogofwarlabs.sc4j.engine.client.display;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Holds how many physical pixels one logical unit of a client's interface covers: the content scale the operating system gives the
 * window's monitor (for example {@code 1.5} at a display scale of 150%) times the user's own interface scale of the mod.
 * <p>
 * The user scale is the engine setting of the interface scale, in percent of the operating system's scale ({@link #toUserScale}).
 */
public final class DisplayScale {
    /**
     * The scale of one physical pixel per logical unit, for example of an offscreen run.
     */
    public static final @NotNull DisplayScale ONE = new DisplayScale(1, 1);

    private static final float PERCENT = 100f;

    /**
     * Creates a {@link DisplayScale} instance.
     *
     * @param contentScale the operating system's scale of the window's monitor
     * @param userScale    the user's interface scale of the mod
     * @return the created {@link DisplayScale} instance
     * @throws IllegalArgumentException if a scale is not a positive finite number
     */
    public static @NotNull DisplayScale of(float contentScale, float userScale) {
        if (!(contentScale > 0) || !(userScale > 0) || !Float.isFinite(contentScale) || !Float.isFinite(userScale)) {
            throw Exceptions.newIllegalArgumentException("Invalid display scale {0} or user scale {1}", contentScale, userScale);
        }

        return new DisplayScale(contentScale, userScale);
    }

    /**
     * Converts an interface scale in percent of the operating system's scale to the user scale.
     *
     * @param percent the interface scale in percent, such as {@code 125}
     * @return the user scale, for example {@code 1.25} for {@code 125}
     * @throws IllegalArgumentException if the percentage is not positive
     */
    public static float toUserScale(int percent) {
        if (percent <= 0) {
            throw Exceptions.newIllegalArgumentException("Invalid interface scale {0}%", percent);
        }

        return percent / PERCENT;
    }


    private final float contentScale;
    private final float userScale;

    private DisplayScale(float contentScale, float userScale) {
        this.contentScale = contentScale;
        this.userScale    = userScale;
    }

    /**
     * @return the operating system's scale of the window's monitor
     */
    public float getContentScale() {
        return this.contentScale;
    }

    /**
     * @return the user's interface scale of the mod
     */
    public float getUserScale() {
        return this.userScale;
    }

    /**
     * @return the physical pixels per logical unit: the content scale times the user scale
     */
    public float getScale() {
        return this.contentScale * this.userScale;
    }

    /**
     * Returns the scale of pictures that the platform shows at whole pixels, such as the pointer: the whole number nearest the scale.
     *
     * @return the whole scale, at least {@code 1}
     */
    public int getWholeScale() {
        return Math.max(1, Math.round(this.getScale()));
    }

    /**
     * Compares this scale with another object.
     *
     * @param other the object
     * @return {@code true} if the other object is a {@link DisplayScale} of the same content and user scale, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof DisplayScale scale && scale.contentScale == this.contentScale && scale.userScale == this.userScale;
    }

    /**
     * @return the hash code of the content and user scale
     */
    @Override
    public int hashCode() {
        return Objects.hash(this.contentScale, this.userScale);
    }

    /**
     * @return the scale as text, for example {@code "1.5 x 1.25"}
     */
    @Override
    public @NotNull String toString() {
        return this.contentScale + " x " + this.userScale;
    }
}
