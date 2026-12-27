package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.projection.SquareProjection;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.render.Canvas;
import org.fogofwarlabs.sc4j.engine.client.view.GameView;
import org.fogofwarlabs.sc4j.engine.client.world.layer.*;
import org.jetbrains.annotations.NotNull;

/**
 * Shows a game's world without pictures, the engine default {@link GameWorld}: the world from above ({@link SquareProjection}), the terrain in
 * the default terrain colours ({@link TerrainLayer}), the units as shapes in team colours ({@link UnitLayer}) with the projectiles as dots over
 * them ({@link ProjectileLayer}), and the bars of the damaged units ({@link SelectionLayer#setDamagedUnitBarsShown}). It uploads nothing; closing
 * it stops the terrain layer listening to the game's terrain.
 */
public class StandardGameWorld implements GameWorld {
    private final @NotNull WorldProjection projection;
    private final @NotNull TerrainColors terrainColors;

    private final @NotNull TerrainLayer terrainLayer;
    private final @NotNull WorldLayer unitLayer;

    /**
     * Creates a {@link StandardGameWorld} instance.
     *
     * @param canvas the canvas the layers draw on
     * @param view   the view of the shown game
     */
    public StandardGameWorld(@NotNull Canvas canvas, @NotNull GameView view) {
        TerrainColors colors = new TerrainColors();

        this.projection    = new SquareProjection();
        this.terrainColors = colors;

        this.terrainLayer = new TerrainLayer(canvas, view, colors);
        this.unitLayer    = UnitLayer.createStandardView(canvas, view);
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
     * @return the unit layer of the world view, drawn over the terrain: the units, then the projectiles
     */
    @Override
    public @NotNull WorldLayer getUnitLayer() {
        return this.unitLayer;
    }

    /**
     * Tells whether the screen's selection layer also draws the bars of the damaged units that are not selected
     * ({@link GameScreen.Builder#setDamagedUnitBarsShown}): it always does.
     *
     * @return {@code true}: damaged units show their bars
     */
    @Override
    public boolean isDamagedUnitBarsShown() {
        return true;
    }

    /**
     * Disposes resources: releases what the layers uploaded. The colour layers upload nothing; the terrain layer stops listening to the terrain.
     */
    @Override
    public void close() {
        this.terrainLayer.close();
    }
}
