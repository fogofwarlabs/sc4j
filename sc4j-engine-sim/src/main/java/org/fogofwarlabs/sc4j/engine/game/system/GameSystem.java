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
 *     <li>{@link #attach} only resolves what the system uses (other systems, columns, pools, event channels) into fields, registers the parts of
 *     its state and adds the system's event listeners ({@link Game#getEvents()}); it draws no random value, changes no simulation state and
 *     computes no state hash.</li>
 *     <li>A system keeps per-entity state in the columns it declares ({@link #declareColumns}), which the game hashes and snapshots with the
 *     pools. It registers any other state it holds in {@link #attach}, such as itself ({@link Game#addStateContributor}); the game mixes and
 *     writes the registered parts after the engine parts, in registration order.</li>
 *     <li>A system iterates entities in pool order and its own data by index, never in a hash-dependent order, and uses
 *     no clock and no floating point.</li>
 * </ul>
 * <p>
 * A system that holds resources outside the game implements {@link AutoCloseable}. {@link Game#close()} closes it after the last tick, before the
 * systems registered ahead of it; {@link Game#create} closes it if the creation fails after the attach began.
 * <p>
 * The interface of a system holds its contract: the state it owns, what each operation does and the events it publishes. The class description of an
 * implementation holds the rules of that implementation. An operation that changes state and that an implementation cannot carry out throws
 * {@link UnsupportedOperationException}; no system implementation of the engine throws it.
 */
public interface GameSystem {
    /**
     * Declares the columns this system keeps per entity; the game creates them in its pools after the columns of the game definition, in system
     * registration order. Called once per game, after every system is created and before the pools exist.
     * <p>
     * The default declares nothing.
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
