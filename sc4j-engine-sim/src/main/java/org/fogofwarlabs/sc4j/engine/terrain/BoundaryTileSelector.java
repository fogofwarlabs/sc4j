package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.jetbrains.annotations.NotNull;

/**
 * Selects the tile of a map cell from the grounds of its corners, such as the boundary tiles where two grounds meet. A map stores the selected
 * tile of every cell; the selection runs where grounds change, such as in a map editor, a map generator or a game that changes its terrain, and
 * the caller writes the selected tiles to the layer of the final tiles ({@link TerrainLayerKey#FINAL_TILE}): {@link #selectTiles} or
 * {@link TerrainLayer#set} while a map is built, {@link GameTerrain#set} in a game. Drawing only shows the stored tiles.
 * <p>
 * A ground and a tile are values of terrain layers. The grounds lie on the corners of the map's cells: a layer over the corner grid, a grid of
 * the map's topology with one more column and row, whose cell {@code (column, row)} holds the ground of the first corner of the map's cell
 * {@code (column, row)} ({@link GridTopology#getCornerX}, corner {@code 0}); its last column and row hold the corners past the map's last column
 * and row. The corner grid matches the map by column and row only, not by world position: on diamond grids its world plane lies half a cell to
 * the right of the map's. So a world position of the map becomes a corner through the corners of the map's grid ({@link GridTopology#getCornerX},
 * {@link GridTopology#getCornerY}), not through {@link GridTopology#findColumn} and {@link GridTopology#findRow} of the corner grid. A selection
 * depends only on the grounds and the cell, so every machine selects the same tiles; it changes nothing.
 * <p>
 * {@link StandardBoundaryTileSelector} is the engine default, a rule over the grounds of a cell's corners; a game replaces it with its own.
 */
public interface BoundaryTileSelector {
    /**
     * Selects the tile of a cell.
     *
     * @param grounds the grounds of the corners, a layer over the corner grid of the map
     * @param column  the column of the cell
     * @param row     the row of the cell
     * @return the tile of the cell, {@code 0} or more
     * @throws IndexOutOfBoundsException if the cell is outside the map, the corner grid without its last column and row
     * @throws IllegalArgumentException  if a ground of the cell's corners has no tiles
     */
    int selectTile(@NotNull TerrainLayer grounds, int column, int row);

    /**
     * Selects the tile of every cell of a map and writes it to the cell of a tile layer.
     *
     * @param grounds the grounds of the corners, a layer over the corner grid of the map
     * @param tiles   receives the tiles, a layer over the map's grid that is not sealed
     * @throws IllegalArgumentException if the corner grid does not have one more column and row than the grid of the tiles, or a ground has no tiles
     * @throws IllegalStateException    if the tile layer is sealed
     */
    default void selectTiles(@NotNull TerrainLayer grounds, @NotNull TerrainLayer tiles) {
        GridTopology cornerGrid = grounds.getGrid();
        GridTopology tileGrid = tiles.getGrid();

        if (cornerGrid.getColumnCount() != tileGrid.getColumnCount() + 1 || cornerGrid.getRowCount() != tileGrid.getRowCount() + 1) {
            throw Exceptions.newIllegalArgumentException("The corner grid of {0} x {1} does not fit the tile grid of {2} x {3}.",
                                                         cornerGrid.getColumnCount(), cornerGrid.getRowCount(),
                                                         tileGrid.getColumnCount(), tileGrid.getRowCount());
        }

        for (int row = 0; row < tileGrid.getRowCount(); row++) {
            for (int column = 0; column < tileGrid.getColumnCount(); column++) {
                tiles.set(column, row, this.selectTile(grounds, column, row));
            }
        }
    }
}
