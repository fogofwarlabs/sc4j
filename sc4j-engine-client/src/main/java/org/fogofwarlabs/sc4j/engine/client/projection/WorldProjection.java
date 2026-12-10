package org.fogofwarlabs.sc4j.engine.client.projection;

import org.fogofwarlabs.sc4j.engine.movement.Direction;
import org.fogofwarlabs.sc4j.engine.movement.DirectionResolution;
import org.jetbrains.annotations.NotNull;

/**
 * Maps world positions (world units, x to the right, y downward) to the projected plane, the screen at zoom {@code 1} before the camera, and
 * back. It also gives the depth order of things on the plane, footprint outlines, screen directions of world facings and map bounds.
 * <p>
 * The bound methods default to the box of the four projected map corners, which fits every affine projection. A projection holds no frame
 * state and its methods allocate nothing. {@link SquareProjection} and {@link IsometricProjection} are the engine defaults.
 */
public interface WorldProjection {
    /**
     * The number of values {@link #outlineFootprint} writes: x and y of four corners.
     */
    int OUTLINE_LENGTH = 8;

    /**
     * Converts a world position to an x of the projected plane.
     *
     * @param worldX the world x
     * @param worldY the world y
     * @return the projected x
     */
    float toProjectedX(float worldX, float worldY);

    /**
     * Converts a world position to a y of the projected plane.
     *
     * @param worldX the world x
     * @param worldY the world y
     * @return the projected y
     */
    float toProjectedY(float worldX, float worldY);

    /**
     * Converts a position of the projected plane to a world x.
     *
     * @param projectedX the projected x
     * @param projectedY the projected y
     * @return the world x, outside the map if the position shows no part of it
     */
    float toWorldX(float projectedX, float projectedY);

    /**
     * Converts a position of the projected plane to a world y.
     *
     * @param projectedX the projected x
     * @param projectedY the projected y
     * @return the world y, outside the map if the position shows no part of it
     */
    float toWorldY(float projectedX, float projectedY);

    /**
     * Reads the depth of a world position; a larger depth draws over a smaller one.
     *
     * @param worldX the world x
     * @param worldY the world y
     * @return the depth
     */
    float getDepth(float worldX, float worldY);

    /**
     * Writes the outline of a world rectangle on the projected plane: the projected corners of the world top-left, top-right, bottom-right and
     * bottom-left corners, in this order, as x and y pairs.
     *
     * @param left    the world x of the left edge
     * @param top     the world y of the top edge
     * @param right   the world x of the right edge
     * @param bottom  the world y of the bottom edge
     * @param corners the {@value #OUTLINE_LENGTH} values written from index {@code 0}
     * @throws IndexOutOfBoundsException if the array is shorter than {@value #OUTLINE_LENGTH}
     */
    default void outlineFootprint(float left, float top, float right, float bottom, float @NotNull [] corners) {
        corners[0] = this.toProjectedX(left, top);
        corners[1] = this.toProjectedY(left, top);
        corners[2] = this.toProjectedX(right, top);
        corners[3] = this.toProjectedY(right, top);
        corners[4] = this.toProjectedX(right, bottom);
        corners[5] = this.toProjectedY(right, bottom);
        corners[6] = this.toProjectedX(left, bottom);
        corners[7] = this.toProjectedY(left, bottom);
    }

    /**
     * Converts a world facing to the direction it shows on the screen, rounded to the nearest direction of the facing's own resolution.
     *
     * @param worldDirection the world direction, step {@code 0} facing up (world y decreasing), clockwise
     * @return the screen direction of the same {@link DirectionResolution}, step {@code 0} facing up the screen, clockwise
     */
    @NotNull Direction toScreenDirection(@NotNull Direction worldDirection);

    /**
     * Reads the left edge of a map's bounds on the projected plane, the smallest projected x of its corners.
     *
     * @param worldWidth  the map width in world units
     * @param worldHeight the map height in world units
     * @return the left edge
     */
    default float getProjectedLeft(float worldWidth, float worldHeight) {
        return Math.min(Math.min(this.toProjectedX(0, 0), this.toProjectedX(worldWidth, 0)),
                        Math.min(this.toProjectedX(worldWidth, worldHeight), this.toProjectedX(0, worldHeight)));
    }

    /**
     * Reads the top edge of a map's bounds on the projected plane, the smallest projected y of its corners.
     *
     * @param worldWidth  the map width in world units
     * @param worldHeight the map height in world units
     * @return the top edge
     */
    default float getProjectedTop(float worldWidth, float worldHeight) {
        return Math.min(Math.min(this.toProjectedY(0, 0), this.toProjectedY(worldWidth, 0)),
                        Math.min(this.toProjectedY(worldWidth, worldHeight), this.toProjectedY(0, worldHeight)));
    }

    /**
     * Reads the right edge of a map's bounds on the projected plane, the largest projected x of its corners.
     *
     * @param worldWidth  the map width in world units
     * @param worldHeight the map height in world units
     * @return the right edge
     */
    default float getProjectedRight(float worldWidth, float worldHeight) {
        return Math.max(Math.max(this.toProjectedX(0, 0), this.toProjectedX(worldWidth, 0)),
                        Math.max(this.toProjectedX(worldWidth, worldHeight), this.toProjectedX(0, worldHeight)));
    }

    /**
     * Reads the bottom edge of a map's bounds on the projected plane, the largest projected y of its corners.
     *
     * @param worldWidth  the map width in world units
     * @param worldHeight the map height in world units
     * @return the bottom edge
     */
    default float getProjectedBottom(float worldWidth, float worldHeight) {
        return Math.max(Math.max(this.toProjectedY(0, 0), this.toProjectedY(worldWidth, 0)),
                        Math.max(this.toProjectedY(worldWidth, worldHeight), this.toProjectedY(0, worldHeight)));
    }
}
