package org.fogofwarlabs.sc4j.engine.resource.graphics;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the pictures of the terrain tiles of a tileset: every tile has the same size and the same footprint ({@link TileShape}), and the
 * tiles are stored top to bottom in one strip one tile wide, tile {@code n} at row {@code n * tileHeight}. Which tile a map cell shows is
 * decided by the map content.
 */
public final class TileGraphics {
    private final int tileWidth;
    private final int tileHeight;
    private final @NotNull TileShape shape;
    private final int tileCount;

    private final @NotNull PixelStorage pixels;

    /**
     * Creates a {@link TileGraphics} instance.
     *
     * @param tileWidth  the width of a tile in pixels, at least {@code 1}
     * @param tileHeight the height of a tile in pixels, at least {@code 1}
     * @param shape      the footprint of every tile in its rectangle
     * @param pixels     the strip of every tile, indexed or RGBA, one tile wide and a whole number of tiles high
     * @throws IllegalArgumentException if a tile is empty, the storage is an alpha storage or it is not a strip of whole tiles
     */
    public TileGraphics(int tileWidth, int tileHeight, @NotNull TileShape shape, @NotNull PixelStorage pixels) {
        if (tileWidth < 1 || tileHeight < 1) {
            throw Exceptions.newIllegalArgumentException("A tile must not be empty: {0}x{1}", tileWidth, tileHeight);
        }

        if (pixels.getPixelFormat() == PixelFormat.ALPHA_8) {
            throw Exceptions.newIllegalArgumentException("The tile storage must be indexed or RGBA.");
        }

        if (pixels.getWidth() != tileWidth || pixels.getHeight() % tileHeight != 0) {
            throw Exceptions.newIllegalArgumentException("The {0}x{1} tile storage is no strip of {2}x{3} tiles.",
                                                         pixels.getWidth(), pixels.getHeight(), tileWidth, tileHeight);
        }

        this.tileWidth  = tileWidth;
        this.tileHeight = tileHeight;
        this.shape      = shape;
        this.tileCount  = pixels.getHeight() / tileHeight;

        this.pixels = pixels;
    }

    /**
     * @return the width of a tile in pixels
     */
    public int getTileWidth() {
        return this.tileWidth;
    }

    /**
     * @return the height of a tile in pixels
     */
    public int getTileHeight() {
        return this.tileHeight;
    }

    /**
     * @return the footprint of every tile in its rectangle
     */
    public @NotNull TileShape getShape() {
        return this.shape;
    }

    /**
     * @return the number of tiles
     */
    public int getTileCount() {
        return this.tileCount;
    }

    /**
     * @return the strip of every tile
     */
    public @NotNull PixelStorage getPixels() {
        return this.pixels;
    }

    /**
     * Returns where a tile starts in the strip.
     *
     * @param tileIndex the tile index, {@code 0} up to {@link #getTileCount()} minus one
     * @return the row of the tile's top pixels in the strip
     * @throws IndexOutOfBoundsException if the index names no tile
     */
    public int getTileY(int tileIndex) {
        if (tileIndex < 0 || tileIndex >= this.tileCount) {
            throw Exceptions.newIndexOutOfBoundsException("No tile {0}; the tileset has {1}.", tileIndex, this.tileCount);
        }

        return tileIndex * this.tileHeight;
    }
}
