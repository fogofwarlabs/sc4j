package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.map.grid.CellRange;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the cells of a grid that a frame's viewport may show: the columns and rows of the cells around the world box of the four corners of the
 * shown area, as the projection maps them back to the world, limited to the grid ({@link CellRange}). The world layers that draw per cell
 * (terrain, tiles, fog) keep one and update it every frame ({@link #update}), so the range allocates nothing. When the cells and the projection
 * line up (square cells shown top-down, diamond cells shown as they are) the range is about the cells the shown area touches; otherwise it also
 * holds cells beside the shown area, which draw outside the screen.
 */
public final class VisibleCellRange {
    private static final int HALF_DIVISOR = 2;
    private static final int VALUES_PER_CORNER = 2;
    private static final int OUTLINE_CORNER_COUNT = WorldProjection.OUTLINE_LENGTH / VALUES_PER_CORNER;

    private final @NotNull CellRange range;

    /**
     * Creates a {@link VisibleCellRange} instance that holds no cell until it is updated.
     */
    public VisibleCellRange() {
        this.range = new CellRange();
    }

    /**
     * @return the first column of the range
     */
    public int getFirstColumn() {
        return this.range.getFirstColumn();
    }

    /**
     * @return the last column of the range, below the first one if the range is empty
     */
    public int getLastColumn() {
        return this.range.getLastColumn();
    }

    /**
     * @return the first row of the range
     */
    public int getFirstRow() {
        return this.range.getFirstRow();
    }

    /**
     * @return the last row of the range, below the first one if the range is empty
     */
    public int getLastRow() {
        return this.range.getLastRow();
    }


    /**
     * Updates the range to the cells of a grid that a viewport may show.
     *
     * @param viewport the frame's viewport
     * @param grid     the grid of the cells
     */
    public void update(@NotNull ViewTransform viewport, @NotNull GridTopology grid) {
        WorldProjection projection = viewport.getProjection();
        float left = viewport.getCameraX();
        float top = viewport.getCameraY();
        float right = viewport.getCameraRight();
        float bottom = viewport.getCameraBottom();
        float topLeftX = projection.toWorldX(left, top);
        float topLeftY = projection.toWorldY(left, top);
        float topRightX = projection.toWorldX(right, top);
        float topRightY = projection.toWorldY(right, top);
        float bottomRightX = projection.toWorldX(right, bottom);
        float bottomRightY = projection.toWorldY(right, bottom);
        float bottomLeftX = projection.toWorldX(left, bottom);
        float bottomLeftY = projection.toWorldY(left, bottom);
        int minimumX = (int) Math.floor(Math.min(Math.min(topLeftX, topRightX), Math.min(bottomRightX, bottomLeftX)));
        int minimumY = (int) Math.floor(Math.min(Math.min(topLeftY, topRightY), Math.min(bottomRightY, bottomLeftY)));
        int maximumX = (int) Math.floor(Math.max(Math.max(topLeftX, topRightX), Math.max(bottomRightX, bottomLeftX)));
        int maximumY = (int) Math.floor(Math.max(Math.max(topLeftY, topRightY), Math.max(bottomRightY, bottomLeftY)));

        this.range.set(grid, minimumX, minimumY, maximumX, maximumY);
    }

    /**
     * Writes the screen outline of a cell through the viewport's projection: the cell's four corners in the grid's clockwise order
     * ({@link GridTopology#getCornerX}), as x and y pairs; for a cell of another corner count, the corners of the world top-left, top-right,
     * bottom-right and bottom-left corners of the box of the cell's size around its centre.
     *
     * @param viewport the frame's viewport
     * @param grid     the grid of the cell
     * @param column   the column
     * @param row      the row
     * @param corners  the {@value WorldProjection#OUTLINE_LENGTH} values written from index {@code 0}
     * @throws IndexOutOfBoundsException if the array is shorter than {@value WorldProjection#OUTLINE_LENGTH}
     */
    public void outlineCell(@NotNull ViewTransform viewport, @NotNull GridTopology grid, int column, int row, float @NotNull [] corners) {
        if (grid.getCornerCount() == OUTLINE_CORNER_COUNT) {
            for (int corner = 0; corner < OUTLINE_CORNER_COUNT; corner++) {
                int cornerX = grid.getCornerX(column, row, corner);
                int cornerY = grid.getCornerY(column, row, corner);

                corners[corner * VALUES_PER_CORNER]     = viewport.worldToScreenX(cornerX, cornerY);
                corners[corner * VALUES_PER_CORNER + 1] = viewport.worldToScreenY(cornerX, cornerY);
            }

            return;
        }

        int left = grid.getCenterX(column, row) - grid.getCellWidth() / HALF_DIVISOR;
        int top = grid.getCenterY(column, row) - grid.getCellHeight() / HALF_DIVISOR;

        viewport.outlineOnScreen(left, top, left + grid.getCellWidth(), top + grid.getCellHeight(), corners);
    }
}
