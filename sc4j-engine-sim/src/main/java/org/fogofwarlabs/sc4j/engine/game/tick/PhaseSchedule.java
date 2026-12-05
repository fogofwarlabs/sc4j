package org.fogofwarlabs.sc4j.engine.game.tick;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Says in which ticks a phase runs. Every phase runs in the ticks that advance the game; the schedule adds paused ticks and setup ticks, and a
 * period with an offset thins every kind of tick out: the phase runs only in the ticks whose game time ({@link GameClock#getGameTime()}) divided
 * by the period leaves the offset. With period {@code 1} a phase runs in every tick of its kinds.
 * <p>
 * A system whose work comes at an interval (the decisions of computer players, the evaluation of triggers) declares the interval as the period
 * of its schedule instead of testing the game time itself.
 */
public final class PhaseSchedule {
    /**
     * Only the ticks that advance the game.
     */
    public static final @NotNull PhaseSchedule RUNNING = new PhaseSchedule(false, false, 1, 0);
    /**
     * The ticks that advance the game and the paused ticks, for example scripts that can end a pause.
     */
    public static final @NotNull PhaseSchedule RUNNING_AND_PAUSED = new PhaseSchedule(true, false, 1, 0);
    /**
     * The ticks that advance the game and the setup ticks before the first tick.
     */
    public static final @NotNull PhaseSchedule RUNNING_AND_SETUP = new PhaseSchedule(false, true, 1, 0);
    /**
     * Every tick: advancing, paused and setup ticks.
     */
    public static final @NotNull PhaseSchedule EVERY_TICK = new PhaseSchedule(true, true, 1, 0);

    private final boolean runWhilePaused;
    private final boolean runInSetup;

    private final int period;
    private final int offset;

    private PhaseSchedule(boolean runWhilePaused, boolean runInSetup, int period, int offset) {
        this.runWhilePaused = runWhilePaused;
        this.runInSetup     = runInSetup;

        this.period = period;
        this.offset = offset;
    }

    /**
     * @return {@code true} if the phase runs in paused ticks, {@code false} otherwise
     */
    public boolean isRunWhilePaused() {
        return this.runWhilePaused;
    }

    /**
     * @return {@code true} if the phase runs in setup ticks, {@code false} otherwise
     */
    public boolean isRunInSetup() {
        return this.runInSetup;
    }

    /**
     * @return the number of ticks of game time from one run of the phase to the next, {@code 1} for every tick
     */
    public int getPeriod() {
        return this.period;
    }

    /**
     * @return the remainder of the game time divided by the period in the ticks the phase runs in, below the period
     */
    public int getOffset() {
        return this.offset;
    }


    /**
     * Creates a {@link PhaseSchedule} instance with the tick kinds of this schedule and a period: the phase runs in the ticks whose game time
     * divided by the period leaves the offset.
     *
     * @param period the number of ticks of game time from one run to the next, at least {@code 1}
     * @param offset the remainder of the game time in the ticks the phase runs in, {@code 0} up to the period minus one
     * @return the created {@link PhaseSchedule} instance
     * @throws IllegalArgumentException if the period is below {@code 1} or the offset is outside {@code 0} to the period minus one
     */
    public @NotNull PhaseSchedule withPeriod(int period, int offset) {
        if (period < 1 || offset < 0 || offset >= period) {
            throw Exceptions.newIllegalArgumentException("Invalid phase period {0} with offset {1}.", period, offset);
        }

        return new PhaseSchedule(this.runWhilePaused, this.runInSetup, period, offset);
    }

    /**
     * Checks whether the phase runs at a game time by the period and the offset; the kind of the tick is checked by the caller.
     *
     * @param gameTime the game time of the tick ({@link GameClock#getGameTime()})
     * @return {@code true} if the game time divided by the period leaves the offset, {@code false} otherwise
     */
    public boolean isDue(int gameTime) {
        return this.period == 1 || gameTime % this.period == this.offset;
    }
}
