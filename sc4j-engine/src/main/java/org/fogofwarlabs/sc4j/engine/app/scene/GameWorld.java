package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.client.game.GameScreen;
import org.fogofwarlabs.sc4j.engine.client.projection.WorldProjection;
import org.fogofwarlabs.sc4j.engine.client.world.layer.PlacementGhost;
import org.fogofwarlabs.sc4j.engine.client.world.layer.TerrainColors;
import org.fogofwarlabs.sc4j.engine.client.world.layer.WorldLayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds how a game screen of the engine's scenes shows one game's world: the projection of the world view and the minimap, the terrain colours of
 * the minimap, the terrain layer drawn first and the unit layer drawn over it, and the ghost of a building that waits for its site. A look creates
 * it for each game or replay ({@link ClientLook#createWorld}); the screen closes it with itself.
 */
public interface GameWorld extends AutoCloseable {
    /**
     * @return the projection of the world view and the minimap
     */
    @NotNull WorldProjection getProjection();

    /**
     * @return the terrain colours of the minimap
     */
    @NotNull TerrainColors getTerrainColors();

    /**
     * @return the terrain layer of the world view, drawn first
     */
    @NotNull WorldLayer getTerrainLayer();

    /**
     * @return the unit layer of the world view, drawn over the terrain
     */
    @NotNull WorldLayer getUnitLayer();

    /**
     * Tells whether the screen's selection layer also draws the bars of the damaged units that are not selected
     * ({@link GameScreen.Builder#setDamagedUnitBarsShown}).
     *
     * @return {@code true} if damaged units show their bars, {@code false} if only selected units show them
     */
    default boolean isDamagedUnitBarsShown() {
        return false;
    }

    /**
     * Finds what draws a building that waits for its site.
     *
     * @return the ghost, or {@code null} for the footprint the placement layer draws
     */
    default @Nullable PlacementGhost findGhost() {
        return null;
    }

    /**
     * Disposes resources: releases what the layers uploaded.
     */
    @Override
    void close();
}
