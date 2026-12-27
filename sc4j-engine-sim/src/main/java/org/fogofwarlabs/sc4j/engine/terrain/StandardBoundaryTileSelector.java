package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TilesetLegend;
import org.jetbrains.annotations.NotNull;

/**
 * Engine default {@link BoundaryTileSelector}: a corner rule over the grounds of a {@link TilesetLegend}, for every grid topology whose corners
 * form a grid of the same topology with one more column and row, such as square and diamond cells. Corner {@code k} of a cell is the cell of the
 * corner grid that holds the position of corner {@code k} of the corner grid's own cell {@code (column, row)} ({@link GridTopology#getCornerX},
 * {@link GridTopology#findColumn}, both of the corner grid): the corners of the cell
 * {@code (column, row)} are {@code (column, row)}, {@code (column + 1, row)}, {@code (column + 1, row + 1)} and {@code (column, row + 1)} in
 * the topology's clockwise order.
 * <p>
 * A ground is a tile code of the legend; the legend order is the ground order, the lowest ground first. A cell shows the highest ground of its
 * corners over the highest ground of its other corners, the lower ground: its case is the corners that have the highest ground, one bit per
 * corner, bit {@code k} for the corner {@code k} of the topology's clockwise order. A cell whose corners all have one ground shows the ground
 * alone. Where three or more grounds meet at the corners of a cell, the corners of the grounds below the lower ground show the lower ground.
 * <p>
 * So a ground covers the cells whose corners all have it, and the boundary tiles lie only in the cells that have some of its corners: a change
 * of the ground of a corner changes the tiles of the cells that share the corner and of no other cell.
 * <p>
 * The tiles of a ground in the legend are its variants one after another. A variant holds the tile of the ground alone, then for each lower
 * ground in ground order one boundary tile per case from {@code 1} up to the case with every bit but one set: the boundary tile of a case over a
 * lower ground is the variant's tile {@code 1 + lower * boundaryCaseCount + case - 1}, {@code lower} being the position of the lower ground in
 * the ground order and {@code boundaryCaseCount} {@code 2^cornerCount - 2} (14 for four corners). So the lowest ground has one tile per variant,
 * the next ground {@code 1 + boundaryCaseCount} and the ground at position {@code p} {@code 1 + p * boundaryCaseCount}. The variant of a cell is
 * {@link TilesetLegend#selectVariant} of its column and row.
 */
public class StandardBoundaryTileSelector implements BoundaryTileSelector {
    private final @NotNull TilesetLegend legend;

    /**
     * Creates a {@link StandardBoundaryTileSelector} instance.
     *
     * @param legend the grounds in ground order, the lowest first, and their tiles
     */
    public StandardBoundaryTileSelector(@NotNull TilesetLegend legend) {
        this.legend = legend;
    }

    /**
     * @return the grounds in ground order, the lowest first, and their tiles
     */
    public @NotNull TilesetLegend getLegend() {
        return this.legend;
    }


    /**
     * Selects the tile of a cell: the tile of the highest ground of the cell's corners over the highest ground of its other corners for the case
     * of the corners that have the highest ground.
     *
     * @param grounds the grounds of the corners, a layer over the corner grid of the map
     * @param column  the column of the cell
     * @param row     the row of the cell
     * @return the tile of the cell, {@code 0} or more
     * @throws IndexOutOfBoundsException if the cell is outside the map, the corner grid without its last column and row
     * @throws IllegalArgumentException  if a ground of the cell's corners is not in the legend or its tile count is not a multiple of its variant size
     */
    @Override
    public int selectTile(@NotNull TerrainLayer grounds, int column, int row) {
        GridTopology cornerGrid = grounds.getGrid();

        if (column < 0 || column >= cornerGrid.getColumnCount() - 1 || row < 0 || row >= cornerGrid.getRowCount() - 1) {
            throw Exceptions.newIndexOutOfBoundsException("The cell {0}, {1} lies outside the map of the corner grid.", column, row);
        }

        int cornerCount = cornerGrid.getCornerCount();
        int boundaryCaseCount = (1 << cornerCount) - 2;
        int[] cornerGrounds = new int[cornerCount];
        int highest = 0;
        int lower = -1;
        int corners = 0;

        for (int corner = 0; corner < cornerCount; corner++) {
            cornerGrounds[corner] = this.findCornerGround(grounds, column, row, corner);
            highest               = Math.max(highest, cornerGrounds[corner]);
        }

        for (int corner = 0; corner < cornerCount; corner++) {
            if (cornerGrounds[corner] == highest) {
                corners |= 1 << corner;
            } else {
                lower = Math.max(lower, cornerGrounds[corner]);
            }
        }

        char code = this.legend.getCodes().charAt(highest);
        int tileCount = this.legend.getVariantCount(code);
        int variantSize = 1 + highest * boundaryCaseCount;

        if (tileCount % variantSize != 0) {
            throw Exceptions.newIllegalArgumentException("The ground {0} has {1} tiles, not variants of {2} tiles.", code, tileCount, variantSize);
        }

        int variant = TilesetLegend.selectVariant(column, row, tileCount / variantSize);
        int tile = lower < 0 ? 0 : 1 + lower * boundaryCaseCount + corners - 1;

        return this.legend.getTile(code, variant * variantSize + tile);
    }

    /**
     * Finds the ground of a corner of a cell: the ground of the cell of the corner grid that holds the position of the corner of the corner grid's
     * own cell {@code (column, row)}.
     *
     * @param grounds the grounds of the corners, a layer over the corner grid of the map
     * @param column  the column of the cell
     * @param row     the row of the cell
     * @param corner  the corner, {@code 0} up to the corner count of the topology excluded
     * @return the position of the ground in the legend order
     * @throws IllegalArgumentException if the ground of the corner is not in the legend
     */
    protected int findCornerGround(@NotNull TerrainLayer grounds, int column, int row, int corner) {
        GridTopology cornerGrid = grounds.getGrid();
        int cornerX = cornerGrid.getCornerX(column, row, corner);
        int cornerY = cornerGrid.getCornerY(column, row, corner);

        return this.findGround(grounds, cornerGrid.findColumn(cornerX, cornerY), cornerGrid.findRow(cornerX, cornerY));
    }

    /**
     * Finds the ground of a corner.
     *
     * @param grounds the grounds of the corners, a layer over the corner grid of the map
     * @param column  the column of the corner in the corner grid
     * @param row     the row of the corner in the corner grid
     * @return the position of the corner's ground in the legend order
     * @throws IllegalArgumentException if the corner's ground is not in the legend
     */
    protected int findGround(@NotNull TerrainLayer grounds, int column, int row) {
        char code = (char) grounds.get(column, row);
        int ground = this.legend.getCodes().indexOf(code);

        if (ground < 0) {
            throw Exceptions.newIllegalArgumentException("The ground {0} of the corner {1}, {2} is not in the legend.", code, column, row);
        }

        return ground;
    }
}
