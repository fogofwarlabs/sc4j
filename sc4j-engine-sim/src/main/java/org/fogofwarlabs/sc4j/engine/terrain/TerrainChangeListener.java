package org.fogofwarlabs.sc4j.engine.terrain;

import org.jetbrains.annotations.NotNull;

/**
 * Hears the changes of a game's terrain ({@link GameTerrain}) with the changed layer and the rectangle of cells that holds every changed cell, so
 * that a reader of derived data, such as walk clearance, sight elevations, a computer player's map knowledge or the client's tile drawing, updates
 * only that part. A system of the game that implements the listener is subscribed when the game is created, in system registration order; the
 * presentation adds its listener to the terrain ({@link GameTerrain#addListener}).
 * <p>
 * A change of one cell, a rectangle, a cell set or a whole layer is heard once, after the cells are set; a restore from a state snapshot is heard
 * once per layer it changed. The rectangle may hold cells that did not change.
 * <p>
 * Determinism contract: a listener that is a system changes only state it owns; the order of the calls is the order of the changes.
 */
@FunctionalInterface
public interface TerrainChangeListener {
    /**
     * Called when cells of a layer of the terrain changed.
     *
     * @param key         the key of the changed layer
     * @param firstColumn the first column of the rectangle that holds the changed cells
     * @param firstRow    the first row of the rectangle
     * @param lastColumn  the last column of the rectangle, inclusive
     * @param lastRow     the last row of the rectangle, inclusive
     */
    void onTerrainChanged(@NotNull TerrainLayerKey key, int firstColumn, int firstRow, int lastColumn, int lastRow);
}
