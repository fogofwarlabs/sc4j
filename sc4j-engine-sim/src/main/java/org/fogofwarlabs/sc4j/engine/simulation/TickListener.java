package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Observes the ticks a {@link Simulation} runs, for example for the presentation that derives effects from the simulation
 * ({@link TickEffects}): every setup tick before the first tick, every run of a tick, the first one and every run again after a restore, and
 * every restore of the game to an earlier tick ({@link Simulation#restore}). A listener hears what runs after it was added.
 * <p>
 * Determinism contract: a listener writes nothing the state hash or the state snapshot covers and issues no command. It reads the game; the
 * one thing it may change is the output of a tick that a system holds for its listeners and neither hashes nor snapshots, such as the sounds
 * the tick's animations asked for, which it drops once it took them and on a restore. The local state that follows the shared state is the
 * systems' own: they rebuild it after every read of a snapshot, before the listeners hear the restore
 * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.LocalStateRebuilder}).
 */
public interface TickListener {
    /**
     * Called after a setup tick ran, before the first tick ({@link Simulation#setupTick}). A setup tick runs once and never again: the effects
     * it raised are final, and a listener submits them with the tick {@link TickEffects#SETUP_TICK}.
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
     * Called after the game was restored to its state before a tick, which runs next: state derived from the later ticks is stale. The game's
     * systems rebuilt their local state already.
     *
     * @param game the game in its restored state
     * @param tick the tick that runs next
     * @implSpec Does nothing.
     */
    default void onRestore(@NotNull Game game, int tick) {
    }
}
