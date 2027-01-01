package org.fogofwarlabs.sc4j.engine.game.tick;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.random.DeterministicRandom;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Runs the ticks of one game in the engine tick order (see the package description): random range, command point, game time, phases and tick
 * number. The game's {@link org.fogofwarlabs.sc4j.engine.simulation.Simulation} is the only driver of its ticks.
 * <p>
 * A tick whose command point or phase throws fails the game: the random generator becomes inactive, the exception propagates and every later
 * tick is refused. A restore to the failed tick or an earlier one clears the failure ({@link #onRestore}); a restore to a later tick keeps it,
 * and a failed setup tick stays failed. {@link #findFailure()} returns the exception for as long as the game is failed.
 * <p>
 * Another thread can request the end of the running tick ({@link #requestStop}). A loop of the game whose length is not limited tests
 * {@link #isStopRequested()} in each iteration and throws a {@link StalledTickException} if the result is {@code true}, which fails the tick. The
 * request is not part of the state hash or of a snapshot. A setup tick receives no request.
 */
public final class TickRunner {
    /**
     * The value of {@link #getRunningTick()} while no tick runs.
     */
    public static final int NO_RUNNING_TICK = -1;

    /**
     * The failed tick of a runner whose ticks did not fail: above every tick.
     */
    private static final int NO_FAILED_TICK = Integer.MAX_VALUE;
    /**
     * The failed tick of a runner whose setup tick failed: below every tick, so no restore clears it.
     */
    private static final int FAILED_SETUP_TICK = Integer.MIN_VALUE;

    /**
     * The value of {@link #run} while no tick runs.
     */
    private static final long NO_RUN = -1L;
    /**
     * The number of the lowest bits of {@link #run} that hold whether a stop was requested and refused. The bits above hold the tick.
     */
    private static final int STOP_BITS = 2;
    private static final long STOP_REQUESTED = 1L;
    private static final long STOP_REFUSED = 2L;

    private final @NotNull Game game;
    private final @NotNull TickPhaseList phases;

    private int failedTick;
    private @Nullable Throwable failure;

    /**
     * The running tick with the state of its stop request, or {@link #NO_RUN}. A single value, so that a request can change it only while its
     * tick runs.
     */
    private final @NotNull AtomicLong run;
    /**
     * The time limit of the last stop request in milliseconds. Written before the request is visible in {@link #run}.
     */
    private volatile long stopTimeLimit;

    /**
     * Creates a {@link TickRunner} instance.
     *
     * @param game   the game
     * @param phases the phases of the game's ticks
     */
    @ApiStatus.Internal
    public TickRunner(@NotNull Game game, @NotNull TickPhaseList phases) {
        this.game   = game;
        this.phases = phases;

        this.failedTick = NO_FAILED_TICK;
        this.failure    = null;

        this.run           = new AtomicLong(NO_RUN);
        this.stopTimeLimit = 0L;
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
     * @return the exception of the failed tick, or {@code null} if the game is not failed ({@link #isFailed()})
     */
    public @Nullable Throwable findFailure() {
        return this.failure;
    }

    /**
     * Returns the tick whose commands and phases run. Can be called on any thread.
     *
     * @return the tick, or {@link #NO_RUNNING_TICK} between two ticks and during a setup tick
     */
    public int getRunningTick() {
        long current = this.run.get();

        return current == NO_RUN ? NO_RUNNING_TICK : (int) (current >> STOP_BITS);
    }

    /**
     * Returns whether the running tick must end. Can be called on any thread. The call is one volatile read.
     *
     * @return {@code true} if the end of the running tick was requested ({@link #requestStop}), {@code false} otherwise
     */
    public boolean isStopRequested() {
        long current = this.run.get();

        return current != NO_RUN && (current & STOP_REQUESTED) != 0;
    }

    /**
     * Returns whether later requests to end the running tick are refused. Can be called on any thread.
     *
     * @return {@code true} if {@link #refuseStop()} was called during the running tick, {@code false} otherwise
     */
    public boolean isStopRefused() {
        long current = this.run.get();

        return current != NO_RUN && (current & STOP_REFUSED) != 0;
    }

    /**
     * Returns the time limit that the tick of the last stop request exceeded ({@link #requestStop}). Can be called on any thread.
     *
     * @return the time in milliseconds, {@code 0} before the first request
     */
    public long getStopTimeLimit() {
        return this.stopTimeLimit;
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

        clock.passBoundary();
        random.setActive(true);

        this.run.set((long) tick << STOP_BITS);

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
        } catch (Throwable exception) {
            this.fail(tick, exception);

            throw exception;
        } finally {
            this.run.set(NO_RUN);

            random.setActive(false);
            clock.passBoundary();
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
        GameClock clock = this.game.getClock();

        clock.passBoundary();
        random.setActive(true);

        try {
            this.phases.runSetup(this.game);
        } catch (Throwable exception) {
            this.fail(FAILED_SETUP_TICK, exception);

            throw exception;
        } finally {
            random.setActive(false);
            clock.passBoundary();
        }
    }

    /**
     * Requests the end of a tick. Can be called on any thread.
     * <p>
     * The request changes nothing if the tick does not run, or if {@link #refuseStop()} was called during the tick. The tick ends only if a loop of
     * the game tests {@link #isStopRequested()}.
     *
     * @param tick      the tick ({@link #getRunningTick()})
     * @param timeLimit the time limit that the tick exceeded, in milliseconds
     * @return {@code true} if the tick runs and its end is requested, {@code false} otherwise
     */
    public boolean requestStop(int tick, long timeLimit) {
        if (tick < 0 || this.getRunningTick() != tick) {
            return false;
        }

        long running = (long) tick << STOP_BITS;

        this.stopTimeLimit = timeLimit;

        return this.run.compareAndSet(running, running | STOP_REQUESTED) || this.getRunningTick() == tick && this.isStopRequested();
    }

    /**
     * Refuses later requests to end the running tick ({@link #requestStop}), for example for a tick in which a debugger paused. An earlier request
     * stays. A {@link org.fogofwarlabs.sc4j.engine.session.TickWatch} does not report the tick after the call. Does nothing while no tick runs. Can
     * be called on any thread.
     */
    public void refuseStop() {
        this.run.updateAndGet(current -> current == NO_RUN ? NO_RUN : current | STOP_REFUSED);
    }

    /**
     * Called when a restore read the game's state from a snapshot ({@link Game#rebuildLocalState}): clears a failure of the restored tick or of a
     * later one; a failure of an earlier tick or of a setup tick stays.
     *
     * @param tick the tick of the restored state, the tick that runs next
     */
    @ApiStatus.Internal
    public void onRestore(int tick) {
        if (tick <= this.failedTick) {
            this.failedTick = NO_FAILED_TICK;
            this.failure    = null;
        }
    }

    private void fail(int tick, @NotNull Throwable exception) {
        this.failedTick = tick;
        this.failure    = exception;
    }

    private void requireUsable() {
        if (this.isFailed()) {
            throw Exceptions.newIllegalStateException("An earlier tick failed; the game cannot run further ticks.");
        }
    }
}
