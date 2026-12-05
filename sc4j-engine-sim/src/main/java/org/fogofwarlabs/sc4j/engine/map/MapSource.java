package org.fogofwarlabs.sc4j.engine.map;

import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.jetbrains.annotations.NotNull;

/**
 * Finds the map of a new game from its setup: the maps a game definition serves ({@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#setMaps}).
 * The game resolves its map once, when it is created, before its systems. A {@link MapCatalog} answers by the setup's map reference; a game that
 * builds its map from its own setup reads the setup's players and options ({@link GameSetup#getOptions()}) as well.
 * <p>
 * Determinism contract: the same setup gives the same map on every machine, so the source answers from the setup only (a map reference by name and
 * digest, the options by value).
 */
@FunctionalInterface
public interface MapSource {
    /**
     * Returns the map of a new game.
     *
     * @param setup the setup of the game
     * @return the map of the setup
     * @throws IllegalArgumentException if the source has no map of the setup
     */
    @NotNull MapModel require(@NotNull GameSetup setup);
}
