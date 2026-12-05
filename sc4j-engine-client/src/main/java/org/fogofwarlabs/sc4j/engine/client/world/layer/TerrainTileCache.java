package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainChangeListener;
import org.fogofwarlabs.sc4j.engine.terrain.TerrainLayerKey;
import org.jetbrains.annotations.NotNull;

import java.util.BitSet;
import java.util.List;

/**
 * Holds one value per tile of a game's terrain that a terrain layer draws, such as a colour or a tile picture: the value of a tile is computed
 * from the terrain ({@link Source}) when the tile is first read and again after a change of a layer it is computed from. The cache hears the
 * terrain ({@link GameTerrain#addListener}) from the first value it computes until it is closed, so a cache that is never read adds no listener,
 * and marks the tiles of every rectangle of those layers it hears: a rectangle of tiles as it is, a rectangle of walk cells as the tiles that
 * hold its cells. Tiles of a terrain that does not change are computed once.
 * <p>
 * The cache runs on the client's thread and allocates nothing after its first read.
 */
public final class TerrainTileCache implements TerrainChangeListener, AutoCloseable {
    private static final int RECTANGLE_CORNER_CELLS = 4;
    private static final int LAST_COLUMN_BIT = 1;
    private static final int LAST_ROW_BIT = 2;

    /**
     * Computes the value of one tile from the terrain.
     */
    @FunctionalInterface
    public interface Source {
        /**
         * Computes the value of a tile.
         *
         * @param terrain the game's terrain
         * @param column  the column of the tile
         * @param row     the row of the tile
         * @return the value
         */
        int computeTile(@NotNull GameTerrain terrain, int column, int row);
    }


    private final @NotNull GameTerrain terrain;
    private final @NotNull List<@NotNull TerrainLayerKey> keys;
    private final @NotNull Source source;

    private final int @NotNull [] values;
    private final @NotNull BitSet current;

    private boolean hearing;
    private boolean closed;

    /**
     * Creates a {@link TerrainTileCache} instance that holds no value yet; it hears the terrain from its first read.
     *
     * @param terrain the game's terrain
     * @param keys    the layers the values are computed from; a change of another layer marks no tile
     * @param source  computes the value of a tile
     */
    public TerrainTileCache(@NotNull GameTerrain terrain, @NotNull List<@NotNull TerrainLayerKey> keys, @NotNull Source source) {
        GridTopology tiles = terrain.getTileGrid();

        this.terrain = terrain;
        this.keys    = List.copyOf(keys);
        this.source  = source;

        this.values  = new int[tiles.getColumnCount() * tiles.getRowCount()];
        this.current = new BitSet(this.values.length);

        this.hearing = false;
        this.closed  = false;
    }

    /**
     * @return the game's terrain the values are computed from
     */
    public @NotNull GameTerrain getTerrain() {
        return this.terrain;
    }

    /**
     * Returns the value of a tile: the value computed last, or a new one if the tile was not read yet or a change marked it. The first value the
     * cache computes makes it hear the terrain, unless it is closed.
     *
     * @param column the column of the tile
     * @param row    the row of the tile
     * @return the value
     * @throws IndexOutOfBoundsException if the tile is outside the terrain
     */
    public int get(int column, int row) {
        GridTopology tiles = this.terrain.getTileGrid();

        if (!tiles.contains(column, row)) {
            throw Exceptions.newIndexOutOfBoundsException("No tile {0}, {1} on the terrain.", column, row);
        }

        int index = row * tiles.getColumnCount() + column;

        if (!this.current.get(index)) {
            if (!this.hearing && !this.closed) {
                this.terrain.addListener(this);
                this.hearing = true;
            }

            this.values[index] = this.source.computeTile(this.terrain, column, row);
            this.current.set(index);
        }

        return this.values[index];
    }

    /**
     * Marks every tile, so that each is computed again when it is read next.
     */
    public void clear() {
        this.current.clear();
    }


    /**
     * Called when cells of a layer of the terrain changed.
     * <p>
     * Marks the tiles of the rectangle if the values are computed from the layer: a rectangle of walk cells marks the tiles that hold its cells.
     *
     * @param key         the key of the changed layer
     * @param firstColumn the first column of the rectangle that holds the changed cells
     * @param firstRow    the first row of the rectangle
     * @param lastColumn  the last column of the rectangle, inclusive
     * @param lastRow     the last row of the rectangle, inclusive
     */
    @Override
    public void onTerrainChanged(@NotNull TerrainLayerKey key, int firstColumn, int firstRow, int lastColumn, int lastRow) {
        if (!this.keys.contains(key)) {
            return;
        }

        if (key.getGrid() == TerrainLayerKey.Grid.TILES) {
            this.mark(firstColumn, firstRow, lastColumn, lastRow);
        } else {
            this.markWalkCells(firstColumn, firstRow, lastColumn, lastRow);
        }
    }

    /**
     * Marks the tiles that hold a rectangle of walk cells: the tiles from the smallest to the largest column and row of the tiles that hold the
     * corners of the rectangle's corner cells, each moved one world unit into its cell, so that a corner on a tile's edge counts for the tile of
     * its cell. In the square and the isometric grids the column and the row of a position each grow along one direction of the world plane, so
     * the tiles of the corners of the corner cells bound the tiles of every cell of the rectangle.
     */
    private void markWalkCells(int firstColumn, int firstRow, int lastColumn, int lastRow) {
        GridTopology walkCells = this.terrain.getWalkGrid();
        GridTopology tiles = this.terrain.getTileGrid();
        int firstTileColumn = Integer.MAX_VALUE;
        int firstTileRow = Integer.MAX_VALUE;
        int lastTileColumn = Integer.MIN_VALUE;
        int lastTileRow = Integer.MIN_VALUE;

        for (int cell = 0; cell < RECTANGLE_CORNER_CELLS; cell++) {
            int column = (cell & LAST_COLUMN_BIT) == 0 ? firstColumn : lastColumn;
            int row = (cell & LAST_ROW_BIT) == 0 ? firstRow : lastRow;
            int centerX = walkCells.getCenterX(column, row);
            int centerY = walkCells.getCenterY(column, row);

            for (int corner = 0; corner < walkCells.getCornerCount(); corner++) {
                int cornerX = walkCells.getCornerX(column, row, corner);
                int cornerY = walkCells.getCornerY(column, row, corner);
                int insideX = cornerX + Integer.signum(centerX - cornerX);
                int insideY = cornerY + Integer.signum(centerY - cornerY);
                int tileColumn = tiles.findColumn(insideX, insideY);
                int tileRow = tiles.findRow(insideX, insideY);

                firstTileColumn = Math.min(firstTileColumn, tileColumn);
                firstTileRow    = Math.min(firstTileRow, tileRow);
                lastTileColumn  = Math.max(lastTileColumn, tileColumn);
                lastTileRow     = Math.max(lastTileRow, tileRow);
            }
        }

        this.mark(firstTileColumn, firstTileRow, lastTileColumn, lastTileRow);
    }

    /**
     * Marks a rectangle of tiles, limited to the terrain.
     */
    private void mark(int firstColumn, int firstRow, int lastColumn, int lastRow) {
        GridTopology tiles = this.terrain.getTileGrid();
        int columnCount = tiles.getColumnCount();
        int fromColumn = Math.max(0, firstColumn);
        int toColumn = Math.min(columnCount - 1, lastColumn);

        if (fromColumn > toColumn) {
            return;
        }

        for (int row = Math.max(0, firstRow); row <= Math.min(tiles.getRowCount() - 1, lastRow); row++) {
            this.current.clear(row * columnCount + fromColumn, row * columnCount + toColumn + 1);
        }
    }

    /**
     * Disposes resources: stops hearing the terrain.
     * <p>
     * A closed cache still computes the tiles it reads but hears no change.
     */
    @Override
    public void close() {
        if (this.hearing) {
            this.terrain.removeListener(this);
        }

        this.hearing = false;
        this.closed  = true;
    }
}
