package org.fogofwarlabs.sc4j.engine.spatial;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the unit bounds of a new game ({@link Game#getUnitBounds()}) once its systems are created and before they are attached: the factory
 * may read the game's content tables, its terrain and its systems (such as a system that keeps the type data a game's memory writes change), but
 * the systems are not attached yet. A game definition sets it with {@link org.fogofwarlabs.sc4j.engine.game.GameDefinition.Builder#setUnitBounds};
 * the engine default reads the unit type table ({@link TableUnitBounds}).
 */
@FunctionalInterface
public interface UnitBoundsFactory {
    /**
     * Creates a {@link UnitBounds} instance of a game.
     *
     * @param game the new game, with its content, terrain and created systems
     * @return the created {@link UnitBounds} instance
     */
    @NotNull UnitBounds create(@NotNull Game game);
}
