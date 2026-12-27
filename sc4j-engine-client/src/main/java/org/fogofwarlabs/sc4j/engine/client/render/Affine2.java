package org.fogofwarlabs.sc4j.engine.client.render;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds a changeable 2D affine transform: a point {@code (x, y)} maps to {@code (scaleX * x + shearX * y + translateX,
 * shearY * x + scaleY * y + translateY)}.
 * <p>
 * {@link #translate}, {@link #scale}, {@link #rotate} and {@link #concatenate} apply their change before the present transform, as the transform
 * of a {@link Canvas} does: the last change is the first to apply to a point.
 */
public final class Affine2 {
    /**
     * The multiplier that combines the values of the hash code.
     */
    private static final int HASH_MULTIPLIER = 31;

    private float scaleX;
    private float shearX;
    private float translateX;

    private float shearY;
    private float scaleY;
    private float translateY;

    /**
     * Creates an {@link Affine2} instance of the identity transform.
     */
    public Affine2() {
        this(1, 0, 0, 0, 1, 0);
    }

    /**
     * Creates an {@link Affine2} instance with the values of another transform.
     *
     * @param transform the transform copied
     */
    public Affine2(@NotNull Affine2 transform) {
        this(transform.scaleX, transform.shearX, transform.translateX, transform.shearY, transform.scaleY, transform.translateY);
    }

    /**
     * Creates an {@link Affine2} instance with the given values.
     *
     * @param scaleX     the factor of x in the mapped x
     * @param shearX     the factor of y in the mapped x
     * @param translateX the offset of the mapped x
     * @param shearY     the factor of x in the mapped y
     * @param scaleY     the factor of y in the mapped y
     * @param translateY the offset of the mapped y
     */
    public Affine2(float scaleX, float shearX, float translateX, float shearY, float scaleY, float translateY) {
        this.scaleX     = scaleX;
        this.shearX     = shearX;
        this.translateX = translateX;

        this.shearY     = shearY;
        this.scaleY     = scaleY;
        this.translateY = translateY;
    }

    /**
     * @return the factor of x in the mapped x
     */
    public float getScaleX() {
        return this.scaleX;
    }

    /**
     * @return the factor of y in the mapped x
     */
    public float getShearX() {
        return this.shearX;
    }

    /**
     * @return the offset of the mapped x
     */
    public float getTranslateX() {
        return this.translateX;
    }

    /**
     * @return the factor of x in the mapped y
     */
    public float getShearY() {
        return this.shearY;
    }

    /**
     * @return the factor of y in the mapped y
     */
    public float getScaleY() {
        return this.scaleY;
    }

    /**
     * @return the offset of the mapped y
     */
    public float getTranslateY() {
        return this.translateY;
    }

    /**
     * @return {@code true} if the transform maps every point to itself, {@code false} otherwise
     */
    public boolean isIdentity() {
        return this.scaleX == 1 && this.shearX == 0 && this.translateX == 0 && this.shearY == 0 && this.scaleY == 1 && this.translateY == 0;
    }


    /**
     * Sets the transform to the identity.
     *
     * @return this instance for chaining
     */
    public @NotNull Affine2 setToIdentity() {
        return this.set(1, 0, 0, 0, 1, 0);
    }

    /**
     * Sets the values of another transform.
     *
     * @param transform the transform copied
     * @return this instance for chaining
     */
    public @NotNull Affine2 set(@NotNull Affine2 transform) {
        return this.set(transform.scaleX, transform.shearX, transform.translateX, transform.shearY, transform.scaleY, transform.translateY);
    }

    /**
     * Sets the given values.
     *
     * @param scaleX     the factor of x in the mapped x
     * @param shearX     the factor of y in the mapped x
     * @param translateX the offset of the mapped x
     * @param shearY     the factor of x in the mapped y
     * @param scaleY     the factor of y in the mapped y
     * @param translateY the offset of the mapped y
     * @return this instance for chaining
     */
    public @NotNull Affine2 set(float scaleX, float shearX, float translateX, float shearY, float scaleY, float translateY) {
        this.scaleX     = scaleX;
        this.shearX     = shearX;
        this.translateX = translateX;

        this.shearY     = shearY;
        this.scaleY     = scaleY;
        this.translateY = translateY;

        return this;
    }

    /**
     * Moves points by an offset before the transform.
     *
     * @param x the offset across
     * @param y the offset down
     * @return this instance for chaining
     */
    public @NotNull Affine2 translate(float x, float y) {
        this.translateX = this.scaleX * x + this.shearX * y + this.translateX;
        this.translateY = this.shearY * x + this.scaleY * y + this.translateY;

        return this;
    }

    /**
     * Scales points about the origin before the transform.
     *
     * @param x the factor across
     * @param y the factor down
     * @return this instance for chaining
     */
    public @NotNull Affine2 scale(float x, float y) {
        this.scaleX *= x;
        this.shearY *= x;
        this.shearX *= y;
        this.scaleY *= y;

        return this;
    }

    /**
     * Rotates points about the origin before the transform; a positive angle turns from the x axis towards the y axis, clockwise with y down.
     *
     * @param radians the angle in radians
     * @return this instance for chaining
     */
    public @NotNull Affine2 rotate(float radians) {
        float cosine = (float) Math.cos(radians);
        float sine = (float) Math.sin(radians);

        return this.set(this.scaleX * cosine + this.shearX * sine, this.shearX * cosine - this.scaleX * sine, this.translateX,
                        this.shearY * cosine + this.scaleY * sine, this.scaleY * cosine - this.shearY * sine, this.translateY);
    }

    /**
     * Applies another transform to points before this one: the result maps a point as this transform maps the point the other maps.
     *
     * @param transform the transform applied first
     * @return this instance for chaining
     */
    public @NotNull Affine2 concatenate(@NotNull Affine2 transform) {
        return this.set(this.scaleX * transform.scaleX + this.shearX * transform.shearY,
                        this.scaleX * transform.shearX + this.shearX * transform.scaleY,
                        this.scaleX * transform.translateX + this.shearX * transform.translateY + this.translateX,
                        this.shearY * transform.scaleX + this.scaleY * transform.shearY,
                        this.shearY * transform.shearX + this.scaleY * transform.scaleY,
                        this.shearY * transform.translateX + this.scaleY * transform.translateY + this.translateY);
    }

    /**
     * Sets the transform to its inverse, which maps every mapped point back.
     *
     * @return this instance for chaining
     * @throws IllegalStateException if the transform maps the plane onto a line or a point and has no inverse
     */
    public @NotNull Affine2 invert() {
        float determinant = this.scaleX * this.scaleY - this.shearX * this.shearY;

        if (determinant == 0 || !Float.isFinite(determinant)) {
            throw Exceptions.newIllegalStateException("The transform has no inverse: {0}", this);
        }

        return this.set(this.scaleY / determinant, -this.shearX / determinant,
                        (this.shearX * this.translateY - this.scaleY * this.translateX) / determinant,
                        -this.shearY / determinant, this.scaleX / determinant,
                        (this.shearY * this.translateX - this.scaleX * this.translateY) / determinant);
    }

    /**
     * Maps a point and returns its x.
     *
     * @param x the point's x
     * @param y the point's y
     * @return the mapped x
     */
    public float transformX(float x, float y) {
        return this.scaleX * x + this.shearX * y + this.translateX;
    }

    /**
     * Maps a point and returns its y.
     *
     * @param x the point's x
     * @param y the point's y
     * @return the mapped y
     */
    public float transformY(float x, float y) {
        return this.shearY * x + this.scaleY * y + this.translateY;
    }


    /**
     * Indicates whether some other object is "equal to" this one.
     *
     * @param other the reference object with which to compare
     * @return {@code true} if this object is the same as the other argument, {@code false} otherwise
     * @implSpec Two transforms are equal when their six values are equal.
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof Affine2 transform &&
               Float.compare(this.scaleX, transform.scaleX) == 0 && Float.compare(this.shearX, transform.shearX) == 0 &&
               Float.compare(this.translateX, transform.translateX) == 0 && Float.compare(this.shearY, transform.shearY) == 0 &&
               Float.compare(this.scaleY, transform.scaleY) == 0 && Float.compare(this.translateY, transform.translateY) == 0;
    }

    /**
     * Returns a hash code value for the object.
     *
     * @return a hash code value for this object
     * @implSpec Combines the six values, consistent with {@link #equals(Object)}; it changes when the transform changes.
     */
    @Override
    public int hashCode() {
        int hash = Float.hashCode(this.scaleX);

        hash = HASH_MULTIPLIER * hash + Float.hashCode(this.shearX);
        hash = HASH_MULTIPLIER * hash + Float.hashCode(this.translateX);
        hash = HASH_MULTIPLIER * hash + Float.hashCode(this.shearY);
        hash = HASH_MULTIPLIER * hash + Float.hashCode(this.scaleY);

        return HASH_MULTIPLIER * hash + Float.hashCode(this.translateY);
    }

    /**
     * {@return a string representation of the object}
     *
     * @implSpec Returns the two rows of the matrix in brackets.
     */
    @Override
    public @NotNull String toString() {
        return "Affine2[[" + this.scaleX + ", " + this.shearX + ", " + this.translateX + "], [" +
               this.shearY + ", " + this.scaleY + ", " + this.translateY + "]]";
    }
}
