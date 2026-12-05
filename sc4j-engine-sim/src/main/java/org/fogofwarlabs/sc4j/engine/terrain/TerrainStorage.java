package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the cells of one layer of a game's terrain in storage the game supplies, such as game memory that the game's own code writes as well
 * ({@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#setTerrainStorage}): the game's layer reads and writes its cells through the
 * storage, so it never goes stale. A cell is the index {@code row * columnCount + column} on the layer's grid; a cell holds a value from
 * {@code 0} up to the largest value of the layer's key.
 * <p>
 * A write of the game's own code to the storage is a change of the terrain that the game reports ({@link GameTerrain#reportChange}): the
 * listeners hear it, and the terrain's state hash and snapshot cover the reported cells as they cover its own changes. A storage that belongs to
 * the game's own state, which the game hashes and snapshots itself ({@link #isGameState()}), is left out of the terrain's state hash and
 * snapshot; the game reports its changes all the same, those of a restore of its own state included.
 * <p>
 * Determinism contract: a read changes nothing; a write changes only its cell.
 */
public interface TerrainStorage {
    /**
     * Creates the storage of a layer for each game.
     */
    @FunctionalInterface
    interface Factory {
        /**
         * Creates the storage of the layer of one game, when the game's terrain is created: while the game is created, or when the game
         * attaches its map ({@link org.fogofwarlabs.sc4j.engine.game.Game#attachMap}).
         *
         * @param context the setup, the map and the systems of the game
         * @param grid    the grid of the layer's cells
         * @return the created storage, holding the game's values of the layer
         */
        @NotNull TerrainStorage create(@NotNull SystemContext context, @NotNull GridTopology grid);
    }

    /**
     * Reads the value of a cell.
     *
     * @param cell the cell index, inside the layer's grid
     * @return the value
     */
    int read(int cell);

    /**
     * Writes the value of a cell.
     *
     * @param cell  the cell index, inside the layer's grid
     * @param value the value, {@code 0} up to the largest value of the layer
     */
    void write(int cell, int value);

    /**
     * Returns whether the storage belongs to the game's own state, which the game hashes and snapshots itself.
     * <p>
     * The default returns {@code false}: the terrain hashes and snapshots the layer.
     *
     * @return {@code true} if the terrain leaves the layer out of its state hash and snapshot, {@code false} otherwise
     */
    default boolean isGameState() {
        return false;
    }
}
