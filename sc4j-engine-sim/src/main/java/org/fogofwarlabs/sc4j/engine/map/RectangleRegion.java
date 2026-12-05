package org.fogofwarlabs.sc4j.engine.map;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Names a rectangle of the world plane with inclusive edges in world units: the engine default {@link WorldRegion} and the shape of the named
 * locations of the engine map format. A unit is in the rectangle when its position is. Its bounds never change; a game that moves it keeps the
 * moved bounds in its own state ({@link org.fogofwarlabs.sc4j.engine.trigger.TriggerRegions}).
 */
public final class RectangleRegion implements WorldRegion {
    /**
     * The divisor that gives the middle of two edges.
     */
    private static final int HALF = 2;

    private final @NotNull String name;

    private final int left;
    private final int top;
    private final int right;
    private final int bottom;

    /**
     * Creates a {@link RectangleRegion} instance.
     *
     * @param name   the name of the region, as the map names it
     * @param left   the left edge
     * @param top    the top edge
     * @param right  the right edge, at least the left edge
     * @param bottom the bottom edge, at least the top edge
     * @throws IllegalArgumentException if an edge lies before its opposite edge
     */
    public RectangleRegion(@NotNull String name, int left, int top, int right, int bottom) {
        if (right < left || bottom < top) {
            throw Exceptions.newIllegalArgumentException("The region {0} has its right or bottom edge before its left or top edge.", name);
        }

        this.name = name;

        this.left   = left;
        this.top    = top;
        this.right  = right;
        this.bottom = bottom;
    }

    /**
     * @return the name of the region
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the left edge
     */
    public int getLeft() {
        return this.left;
    }

    /**
     * @return the top edge
     */
    public int getTop() {
        return this.top;
    }

    /**
     * @return the right edge, inclusive
     */
    public int getRight() {
        return this.right;
    }

    /**
     * @return the bottom edge, inclusive
     */
    public int getBottom() {
        return this.bottom;
    }

    /**
     * @return the x coordinate of the point units are created at in the region: the middle of the left and right edges
     */
    @Override
    public int getCenterX() {
        return this.left + (this.right - this.left) / HALF;
    }

    /**
     * @return the y coordinate of the point units are created at in the region: the middle of the top and bottom edges
     */
    @Override
    public int getCenterY() {
        return this.top + (this.bottom - this.top) / HALF;
    }


    /**
     * Checks whether a point lies in the region.
     * <p>
     * A point lies in the rectangle when it lies within its edges.
     *
     * @param x the x coordinate
     * @param y the y coordinate
     * @return {@code true} if the point lies in the region, {@code false} otherwise
     */
    @Override
    public boolean contains(int x, int y) {
        return x >= this.left && x <= this.right && y >= this.top && y <= this.bottom;
    }

    /**
     * @return the name, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return this.name;
    }
}
