package org.fogofwarlabs.sc4j.engine.client.render.upload;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.render.TextureArray;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Holds the tiles of a tileset as layers of texture arrays ({@link TileArrayPreparation}): tile {@code n} is layer
 * {@code n % getLayersPerArray()} of array {@code n / getLayersPerArray()}, so a tileset with more tiles than an array holds spans several
 * arrays. Closing closes the arrays.
 */
public final class TileTextures implements GpuResource {
    private final @NotNull List<@NotNull TextureArray> arrays;
    private final int layersPerArray;
    private final int tileCount;

    /**
     * Creates a {@link TileTextures} instance that owns texture arrays.
     *
     * @param arrays         the arrays, every one but the last full
     * @param layersPerArray the layers of a full array
     * @param tileCount      the number of tiles
     */
    TileTextures(@NotNull List<@NotNull TextureArray> arrays, int layersPerArray, int tileCount) {
        this.arrays         = List.copyOf(arrays);
        this.layersPerArray = layersPerArray;
        this.tileCount      = tileCount;
    }

    /**
     * @return the arrays in tile order, unmodifiable
     */
    public @NotNull List<@NotNull TextureArray> getArrays() {
        return this.arrays;
    }

    /**
     * @return the layers of a full array
     */
    public int getLayersPerArray() {
        return this.layersPerArray;
    }

    /**
     * @return the number of tiles
     */
    public int getTileCount() {
        return this.tileCount;
    }

    /**
     * @return the bytes the device stores for the arrays, in their stored formats
     */
    @Override
    public long getDeviceBytes() {
        long bytes = 0;

        for (TextureArray array : this.arrays) {
            bytes += array.getLayout().getStoredSize();
        }

        return bytes;
    }


    /**
     * Returns the array that holds a tile.
     *
     * @param tileIndex the tile index, {@code 0} up to {@link #getTileCount()} minus one
     * @return the array of the tile
     * @throws IndexOutOfBoundsException if the index names no tile
     */
    public @NotNull TextureArray getTileArray(int tileIndex) {
        this.requireTile(tileIndex);

        return this.arrays.get(tileIndex / this.layersPerArray);
    }

    /**
     * Returns the layer of a tile in its array ({@link #getTileArray}).
     *
     * @param tileIndex the tile index, {@code 0} up to {@link #getTileCount()} minus one
     * @return the layer of the tile
     * @throws IndexOutOfBoundsException if the index names no tile
     */
    public int getTileLayer(int tileIndex) {
        this.requireTile(tileIndex);

        return tileIndex % this.layersPerArray;
    }

    private void requireTile(int tileIndex) {
        if (tileIndex < 0 || tileIndex >= this.tileCount) {
            throw Exceptions.newIndexOutOfBoundsException("No tile {0}; the tileset has {1}.", tileIndex, this.tileCount);
        }
    }


    /**
     * Disposes resources: closes the arrays. Closing again does nothing.
     */
    @Override
    public void close() {
        for (TextureArray array : this.arrays) {
            IgnoreException.execute(
                    array::close
            );
        }
    }
}
