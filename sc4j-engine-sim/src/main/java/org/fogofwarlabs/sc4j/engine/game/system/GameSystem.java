package org.fogofwarlabs.sc4j.engine.game.system;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Represents one replaceable part of the simulation, created once per game.
 * <p>
 * Determinism contract:
 * <ul>
 *     <li>The game creates the systems in registration order, then calls {@link #declareColumns} on each, in the same order, before it
 *     creates the pools, and then {@link #attach} on each, in the same order, after every system, pool and the random generator exist.</li>
 *     <li>{@link #attach} only resolves what the system uses (other systems, columns, pools) into fields; it draws no random value and changes no
 *     simulation state. The world is set up afterwards, by the mod.</li>
 *     <li>A system that holds simulation state implements {@link org.fogofwarlabs.sc4j.engine.state.StateHashContributor}; the game mixes it after
 *     the engine parts, in registration order.</li>
 *     <li>A system iterates entities in pool order and its own data by index, never in a hash-dependent order, and uses
 *     no clock and no floating point.</li>
 * </ul>
 * <p>
 * A system that holds resources outside the game, such as a script machine, implements {@link AutoCloseable}. When the creation of a game
 * fails once the attach of its systems began, {@link Game#create} closes every system whose attach was called, the failed one included, in
 * reverse attach order; a created game closes none of its systems, and its owner releases what they hold.
 */
public interface GameSystem {
    /**
     * Declares the columns this system keeps per entity, such as its per-unit state; the game creates them in its pools after the columns of
     * the game definition, in system registration order. Called once per game, after every system is created and before the pools exist; the
     * default declares nothing.
     *
     * @param registrar receives the columns
     */
    default void declareColumns(@NotNull ColumnRegistrar registrar) {
    }

    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     *
     * @param game the game
     */
    void attach(@NotNull Game game);
}
