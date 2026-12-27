package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Describes one frame of a {@link SpriteLayout}: the rectangle of stored pixels relative to the layout's frame box and where that rectangle
 * starts in the atlas, all in layout units. The rectangle may start left of or above the box and end past it. Pixels outside the rectangle
 * are transparent. Frames with the same pixels share one atlas rectangle.
 */
public final class SpriteFrame {
    private final int x;
    private final int y;
    private final int width;
    private final int height;

    private final int atlasX;
    private final int atlasY;

    /**
     * Creates a {@link SpriteFrame} instance.
     *
     * @param x      the left of the stored rectangle relative to the frame box, in layout units, may be negative
     * @param y      the top of the stored rectangle relative to the frame box, in layout units, may be negative
     * @param width  the width of the stored rectangle, at least {@code 0}
     * @param height the height of the stored rectangle, at least {@code 0}
     * @param atlasX the left of the rectangle in the atlas, at least {@code 0}
     * @param atlasY the top of the rectangle in the atlas, at least {@code 0}
     * @throws IllegalArgumentException if the size or an atlas position is negative
     */
    public SpriteFrame(int x, int y, int width, int height, int atlasX, int atlasY) {
        if (width < 0 || height < 0 || atlasX < 0 || atlasY < 0) {
            throw Exceptions.newIllegalArgumentException("Negative sprite frame value: {0}x{1} at {2}, {3} in the atlas",
                                                         width, height, atlasX, atlasY);
        }

        this.x      = x;
        this.y      = y;
        this.width  = width;
        this.height = height;

        this.atlasX = atlasX;
        this.atlasY = atlasY;
    }

    /**
     * @return the left of the stored rectangle relative to the frame box, in layout units
     */
    public int getX() {
        return this.x;
    }

    /**
     * @return the top of the stored rectangle relative to the frame box, in layout units
     */
    public int getY() {
        return this.y;
    }

    /**
     * @return the width of the stored rectangle in layout units
     */
    public int getWidth() {
        return this.width;
    }

    /**
     * @return the height of the stored rectangle in layout units
     */
    public int getHeight() {
        return this.height;
    }

    /**
     * @return the left of the rectangle in the atlas, in layout units
     */
    public int getAtlasX() {
        return this.atlasX;
    }

    /**
     * @return the top of the rectangle in the atlas, in layout units
     */
    public int getAtlasY() {
        return this.atlasY;
    }


    /**
     * @return {@code true} if the frame stores no pixels (zero width or height), {@code false} otherwise
     */
    public boolean isEmpty() {
        return this.width == 0 || this.height == 0;
    }

    /**
     * Checks whether two frames show the same stored pixels.
     *
     * @param other the other frame
     * @return {@code true} if both frames have the same atlas rectangle, {@code false} otherwise
     */
    public boolean hasSamePixels(@NotNull SpriteFrame other) {
        return this.atlasX == other.atlasX && this.atlasY == other.atlasY && this.width == other.width && this.height == other.height;
    }
}
