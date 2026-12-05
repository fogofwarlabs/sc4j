package org.fogofwarlabs.sc4j.engine.map;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Puts what a map holds into a new game before its first tick: its content settings, its preplaced units and the start units of the players.
 * A game definition registers one ({@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#setMapPopulator}); the engine default is
 * {@link StandardMapPopulator}. A game runs it once it is created, after its initializers, when it has a map.
 * <p>
 * Determinism contract: the populator spawns through the unit lifecycle of the game ({@link Game#getUnitLifecycle()}) in a fixed order and
 * draws random values only from the game's generator.
 */
@FunctionalInterface
public interface MapPopulator {
    /**
     * A populator that puts nothing into the game.
     */
    @NotNull MapPopulator NONE = (game, map) -> {
    };

    /**
     * Puts the content of a map into a new game.
     *
     * @param game the game, created and attached
     * @param map  the game's map
     */
    void populate(@NotNull Game game, @NotNull MapModel map);
}
