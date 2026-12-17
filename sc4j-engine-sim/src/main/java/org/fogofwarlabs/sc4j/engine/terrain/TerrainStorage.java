package org.fogofwarlabs.sc4j.engine.terrain;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.fogofwarlabs.sc4j.engine.game.system.SystemContext;
import org.fogofwarlabs.sc4j.engine.map.grid.GridTopology;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the cells of one layer of a game's terrain in storage the game supplies
 * ({@link GameDefinition.Builder#setTerrainStorage}); the layer reads and writes its cells through it. A
 * cell is the index {@code row * columnCount + column} on the layer's grid and holds a value from {@code 0} up to the largest value of the
 * layer's key.
 * <p>
 * The game reports writes of its own code to the storage as terrain changes ({@link GameTerrain#reportChange}), restores of its own state
 * included. A storage that belongs to the game's own state ({@link #isGameState()}) is left out of the terrain's state hash and snapshot.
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
         * Creates the storage of the layer of one game when the game's terrain is created, either with the game or when the game attaches its
         * map ({@link Game#attachMap}).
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
     * Checks whether the storage belongs to the game's own state, which the game hashes and snapshots itself.
     *
     * @return {@code true} if the terrain leaves the layer out of its state hash and snapshot, {@code false} otherwise
     * @implSpec Returns {@code false}.
     */
    default boolean isGameState() {
        return false;
    }
}
