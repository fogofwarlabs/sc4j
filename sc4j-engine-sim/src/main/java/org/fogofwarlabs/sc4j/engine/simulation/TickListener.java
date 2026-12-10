package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Observes a {@link Simulation}: every setup tick, every run of a tick (also a run again after a restore) and every restore of the game to an
 * earlier tick ({@link Simulation#restore}). A listener hears what runs after it is added.
 * <p>
 * Determinism contract: a listener writes nothing the state hash or the state snapshot covers and issues no command. It may only take the
 * tick output that a system holds for its listeners outside the hash and the snapshot, such as requested sounds.
 */
public interface TickListener {
    /**
     * Called after a setup tick ran, before the first tick ({@link Simulation#setupTick}). A setup tick never runs again; its effects are
     * submitted with the tick {@link TickEffects#SETUP_TICK}.
     *
     * @param game the game in its state after the setup tick
     * @implSpec Does nothing.
     */
    default void onSetupTick(@NotNull Game game) {
    }

    /**
     * Called after a tick ran, for the first time or again after a restore.
     *
     * @param game the game in its state after the tick
     * @param tick the tick, {@code 0} for the first
     */
    void onTick(@NotNull Game game, int tick);

    /**
     * Called after the game is restored to its state before a tick, which runs next. The systems have rebuilt their local state.
     *
     * @param game the game in its restored state
     * @param tick the tick that runs next
     * @implSpec Does nothing.
     */
    default void onRestore(@NotNull Game game, int tick) {
    }
}
