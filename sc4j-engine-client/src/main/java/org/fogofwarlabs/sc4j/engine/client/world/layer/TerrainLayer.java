package org.fogofwarlabs.sc4j.engine.client.world.layer;

import org.fogofwarlabs.sc4j.engine.client.camera.ViewTransform;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.fogofwarlabs.sc4j.engine.terrain.GameTerrain;
import org.jetbrains.annotations.NotNull;

/**
 * Engine default terrain {@link WorldLayer} without tile pictures: fills every tile the viewport may show with its {@link TerrainColors} colour.
 * <p>
 * A tile's colour is cached ({@link TerrainTileCache}) and computed again after the terrain changed a layer it comes from
 * ({@link TerrainColors#getColorLayers}). The layer listens to the terrain from its first draw until it is closed.
 */
public final class TerrainLayer implements WorldLayer, AutoCloseable {
    private final @NotNull Canvas canvas;
    private final @NotNull TerrainTileCache colors;

    private final @NotNull VisibleCellRange cells;
    private final float @NotNull [] corners;

    /**
     * Creates a {@link TerrainLayer} instance for the terrain of the view's game.
     *
     * @param canvas the canvas the layer draws on
     * @param view   the game view
     * @param colors the terrain colours
     */
    public TerrainLayer(@NotNull Canvas canvas, @NotNull GameView view, @NotNull TerrainColors colors) {
        GameTerrain terrain = view.getTerrain();

        this.canvas = canvas;
        this.colors = new TerrainTileCache(terrain, colors.getColorLayers(terrain), colors::getDrawColor);

        this.cells   = new VisibleCellRange();
        this.corners = new float[WorldProjection.OUTLINE_LENGTH];
    }

    /**
     * Returns the colour the layer draws a tile in.
     *
     * @param column the column of the tile
     * @param row    the row of the tile
     * @return the colour, packed {@code 0xRRGGBBAA} as a draw colour of the {@link Canvas}
     * @throws IndexOutOfBoundsException if the tile is outside the terrain
     */
    int getDrawColor(int column, int row) {
        return this.colors.get(column, row);
    }

    /**
     * Draws the layer for a frame: the colour of every tile the viewport may show.
     *
     * @param viewport the frame's viewport
     */
    @Override
    public void draw(@NotNull ViewTransform viewport) {
        GridTopology tiles = this.colors.getTerrain().getTileGrid();

        this.cells.update(viewport, tiles);

        for (int row = this.cells.getFirstRow(); row <= this.cells.getLastRow(); row++) {
            for (int column = this.cells.getFirstColumn(); column <= this.cells.getLastColumn(); column++) {
                this.cells.outlineCell(viewport, tiles, column, row, this.corners);
                this.canvas.fillQuadrilateral(this.corners, this.colors.get(column, row));
            }
        }
    }

    /**
     * Disposes resources: stops listening to the terrain.
     */
    @Override
    public void close() {
        this.colors.close();
    }
}
