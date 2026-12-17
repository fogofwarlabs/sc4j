package org.fogofwarlabs.sc4j.engine.map;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameDefinition;
import org.jetbrains.annotations.NotNull;

/**
 * Puts a map's content settings, preplaced units and player start units into a new game. The game runs it once after its initializers when it
 * has a map ({@link GameDefinition.Builder#setMapPopulator}); the engine default is
 * {@link StandardMapPopulator}.
 * <p>
 * Determinism contract: the populator spawns through the unit lifecycle of the game ({@link Game#getUnitLifecycle()}) in a fixed order and
 * draws random values only from the game's random generator.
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
