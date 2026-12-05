package org.fogofwarlabs.sc4j.engine.client.ui;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;

/**
 * Holds the space of a target of a fixed size that a renderer shows scaled on the surface, for example a game's compose target of its native
 * resolution drawn letterboxed into the window: its origin lies at a point of the surface and one unit of the space covers a scale of surface
 * units on each axis. The renderer sets the placement whenever it places the target anew ({@link #setPlacement}); the space starts at the
 * surface's origin at the scale {@code 1}.
 */
public final class ScaledUiSpace implements UiSpace {
    private final float width;
    private final float height;

    private float left;
    private float top;
    private float scaleX;
    private float scaleY;

    /**
     * Creates a {@link ScaledUiSpace} instance at the surface's origin at the scale {@code 1}.
     *
     * @param width  the width of the space in its own units
     * @param height the height of the space in its own units
     * @throws IllegalArgumentException if a size is not positive
     */
    public ScaledUiSpace(float width, float height) {
        if (!(width > 0) || !(height > 0)) {
            throw Exceptions.newIllegalArgumentException("Invalid size of a scaled space: {0} x {1}", width, height);
        }

        this.width  = width;
        this.height = height;

        this.left   = 0;
        this.top    = 0;
        this.scaleX = 1;
        this.scaleY = 1;
    }

    /**
     * @return the width of the space in its own units, the width its layers are placed in
     */
    @Override
    public float getWidth() {
        return this.width;
    }

    /**
     * @return the height of the space in its own units, the height its layers are placed in
     */
    @Override
    public float getHeight() {
        return this.height;
    }

    /**
     * @return the x of the space's origin on the surface, in logical units
     */
    public float getLeft() {
        return this.left;
    }

    /**
     * @return the y of the space's origin on the surface, in logical units
     */
    public float getTop() {
        return this.top;
    }

    /**
     * @return the surface units one unit of the space covers horizontally
     */
    public float getScaleX() {
        return this.scaleX;
    }

    /**
     * @return the surface units one unit of the space covers vertically
     */
    public float getScaleY() {
        return this.scaleY;
    }

    /**
     * Sets where the renderer shows the space on the surface.
     *
     * @param left   the x of the space's origin on the surface, in logical units
     * @param top    the y of the space's origin on the surface, in logical units
     * @param scaleX the surface units one unit of the space covers horizontally
     * @param scaleY the surface units one unit of the space covers vertically
     * @throws IllegalArgumentException if a scale is not positive and finite
     */
    public void setPlacement(float left, float top, float scaleX, float scaleY) {
        if (!(scaleX > 0) || !(scaleY > 0) || Float.isInfinite(scaleX) || Float.isInfinite(scaleY)) {
            throw Exceptions.newIllegalArgumentException("Invalid scale of a scaled space: {0} x {1}", scaleX, scaleY);
        }

        this.left   = left;
        this.top    = top;
        this.scaleX = scaleX;
        this.scaleY = scaleY;
    }


    /**
     * Maps an x of the stack's surface into the space.
     *
     * @param surfaceX the x on the surface, in logical units
     * @return the x in the space's units
     */
    @Override
    public float toSpaceX(float surfaceX) {
        return (surfaceX - this.left) / this.scaleX;
    }

    /**
     * Maps a y of the stack's surface into the space.
     *
     * @param surfaceY the y on the surface, in logical units
     * @return the y in the space's units
     */
    @Override
    public float toSpaceY(float surfaceY) {
        return (surfaceY - this.top) / this.scaleY;
    }
}
