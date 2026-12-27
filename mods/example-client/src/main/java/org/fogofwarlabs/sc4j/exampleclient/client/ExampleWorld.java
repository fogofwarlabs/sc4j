package org.fogofwarlabs.sc4j.exampleclient.client;

import org.fogofwarlabs.sc4j.engine.app.scene.GameWorld;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.TerrainColors;
import org.fogofwarlabs.sc4j.engine.client.world.layer.TerrainLayer;
import org.fogofwarlabs.sc4j.engine.client.world.layer.WorldLayer;
import org.jetbrains.annotations.NotNull;

/**
 * Shows a game's world without pictures in the example's own way: the world from above ({@link SquareProjection}), the terrain in sand and
 * slate colours ({@link TerrainLayer}) and the units as diamonds ({@link ShapeLayer}). It uploads nothing; closing it stops the terrain layer
 * listening to the game's terrain.
 */
public final class ExampleWorld implements GameWorld {
    private static final int @NotNull [] GROUND_COLORS = {0xFFB8A27A, 0xFF9C8660};
    private static final int OBSTACLE_COLOR = 0xFF4A5058;

    private final @NotNull WorldProjection projection;
    private final @NotNull TerrainColors terrainColors;

    private final @NotNull TerrainLayer terrainLayer;
    private final @NotNull WorldLayer unitLayer;

    /**
     * Creates an {@link ExampleWorld} instance.
     *
     * @param canvas the canvas the layers draw on
     * @param view   the view of the shown game
     */
    public ExampleWorld(@NotNull Canvas canvas, @NotNull GameView view) {
        TerrainColors colors = new TerrainColors(GROUND_COLORS, OBSTACLE_COLOR);

        this.projection    = new SquareProjection();
        this.terrainColors = colors;

        this.terrainLayer = new TerrainLayer(canvas, view, colors);
        this.unitLayer    = new ShapeLayer(canvas, view);
    }

    /**
     * @return the projection of the world view and the minimap
     */
    @Override
    public @NotNull WorldProjection getProjection() {
        return this.projection;
    }

    /**
     * @return the terrain colours of the minimap
     */
    @Override
    public @NotNull TerrainColors getTerrainColors() {
        return this.terrainColors;
    }

    /**
     * @return the terrain layer of the world view, drawn first
     */
    @Override
    public @NotNull WorldLayer getTerrainLayer() {
        return this.terrainLayer;
    }

    /**
     * @return the unit layer of the world view, drawn over the terrain
     */
    @Override
    public @NotNull WorldLayer getUnitLayer() {
        return this.unitLayer;
    }

    /**
     * Disposes resources: releases what the layers uploaded. The shape layer uploads nothing; the terrain layer stops listening to the terrain.
     */
    @Override
    public void close() {
        this.terrainLayer.close();
    }
}
