package org.fogofwarlabs.sc4j.engine.game.tick;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * Runs the ticks of one game inside the engine tick skeleton (see the package description): random range, command application point, game
 * time, phases and tick number. The game creates its runner; the game's {@link org.fogofwarlabs.sc4j.engine.simulation.Simulation}, the one
 * driver of its ticks, runs them and fills the command point. Its construction and its tick runs are engine internals: no other caller runs a
 * game's ticks.
 * <p>
 * A tick whose command point or phase throws fails the game: the random generator becomes inactive, the exception propagates and every later
 * tick is refused, because the game state is then only partly updated. A restore of the game's state from a snapshot of the failed tick or of
 * an earlier one ends the failure ({@link #onRestore}): the restored game runs its ticks again from there, and the same commands fail the same
 * tick again. A restore to a later tick keeps the failure, and a failed setup tick stays failed, since no restore runs the setup ticks again.
 */
public final class TickRunner {
    /**
     * The failed tick of a runner whose ticks did not fail: above every tick, so that a restore leaves it as it is.
     */
    private static final int NO_FAILED_TICK = Integer.MAX_VALUE;
    /**
     * The failed tick of a runner whose setup tick failed: below every tick, so that no restore ends the failure.
     */
    private static final int FAILED_SETUP_TICK = Integer.MIN_VALUE;

    private final @NotNull Game game;
    private final @NotNull TickPhaseList phases;

    private int failedTick;

    /**
     * Creates a {@link TickRunner} instance. Only the game creates its runner.
     *
     * @param game   the game
     * @param phases the phases of the game's ticks
     */
    @ApiStatus.Internal
    public TickRunner(@NotNull Game game, @NotNull TickPhaseList phases) {
        this.game   = game;
        this.phases = phases;

        this.failedTick = NO_FAILED_TICK;
    }

    /**
     * @return the phases of the game's ticks
     */
    public @NotNull TickPhaseList getPhases() {
        return this.phases;
    }

    /**
     * @return {@code true} if a tick failed and no tick runs until a restore to the failed tick or an earlier one, {@code false} otherwise
     */
    public boolean isFailed() {
        return this.failedTick != NO_FAILED_TICK;
    }


    /**
     * Runs one tick for the game's simulation: activates the random generator, runs the command point, advances the game time, runs the
     * running phases and frees the slots of the units whose dying ended ({@link UnitLifecycle#releaseDyingUnits}) (or, while the game is paused
     * or its driver holds the tick, only runs the phases that run while paused), advances the tick number and deactivates the random generator.
     *
     * @param commandPoint applies the commands of the tick, the only external input of the simulation
     * @throws IllegalStateException if an earlier tick failed
     */
    @ApiStatus.Internal
    public void runTick(@NotNull Runnable commandPoint) {
        this.requireUsable();

        DeterministicRandom random = this.game.getRandom();
        GameClock clock = this.game.getClock();
        int tick = clock.getTick();
        boolean completed = false;

        random.setActive(true);

        try {
            commandPoint.run();

            if (clock.isTickPaused()) {
                this.phases.runPaused(this.game);
            } else {
                clock.advanceGameTime();
                this.phases.runRunning(this.game);
                this.game.getUnitLifecycle().releaseDyingUnits();
            }

            clock.endTick();

            completed = true;
        } finally {
            random.setActive(false);

            if (!completed) {
                this.failedTick = tick;
            }
        }
    }

    /**
     * Runs one setup tick for the game's simulation: the setup phases inside an active random range, without commands, tick number or game time.
     *
     * @throws IllegalStateException if an earlier tick failed
     */
    @ApiStatus.Internal
    public void runSetupTick() {
        this.requireUsable();

        DeterministicRandom random = this.game.getRandom();
        boolean completed = false;

        random.setActive(true);

        try {
            this.phases.runSetup(this.game);

            completed = true;
        } finally {
            random.setActive(false);

            if (!completed) {
                this.failedTick = FAILED_SETUP_TICK;
            }
        }
    }

    /**
     * Called when a restore read the game's state from a snapshot ({@link Game#rebuildLocalState}): a failure of the restored tick or of a later
     * one ends, so that the game runs its ticks again from there; a failure of an earlier tick or of a setup tick stays.
     *
     * @param tick the tick of the restored state, the tick that runs next
     */
    @ApiStatus.Internal
    public void onRestore(int tick) {
        if (tick <= this.failedTick) {
            this.failedTick = NO_FAILED_TICK;
        }
    }

    private void requireUsable() {
        if (this.isFailed()) {
            throw Exceptions.newIllegalStateException("An earlier tick failed; the game cannot run further ticks.");
        }
    }
}
