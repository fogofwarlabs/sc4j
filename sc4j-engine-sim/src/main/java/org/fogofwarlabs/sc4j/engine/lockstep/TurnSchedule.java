package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Describes the turn timing of a lockstep session: a turn step every {@link #getTicksPerTurn()} ticks, and the latency in turn steps,
 * the local turns kept in transit ({@link TurnExchange}). A command submitted between two turn steps runs on every machine
 * {@link #getLatencyTurns()} turn steps after the next one.
 * <p>
 * Turn steps count every tick, paused ticks included: a paused game keeps exchanging turns, so the command that resumes it arrives.
 */
public final class TurnSchedule {
    private final int ticksPerTurn;
    private final int latencyTurns;

    /**
     * Creates a {@link TurnSchedule} instance.
     *
     * @param ticksPerTurn the ticks of one turn, at least {@code 1}
     * @param latencyTurns the local turns kept in transit, at least {@code 1}
     * @throws IllegalArgumentException if a value is below {@code 1}
     */
    public TurnSchedule(int ticksPerTurn, int latencyTurns) {
        if (ticksPerTurn < 1 || latencyTurns < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid turn schedule: {0} ticks per turn, {1} turns in transit.",
                                                         ticksPerTurn, latencyTurns);
        }

        this.ticksPerTurn = ticksPerTurn;
        this.latencyTurns = latencyTurns;
    }

    /**
     * @return the ticks of one turn
     */
    public int getTicksPerTurn() {
        return this.ticksPerTurn;
    }

    /**
     * @return the local turns kept in transit, the latency in turn steps
     */
    public int getLatencyTurns() {
        return this.latencyTurns;
    }


    /**
     * Tests whether a tick runs a turn step.
     *
     * @param tick the tick, {@code 0} for the first
     * @return {@code true} if the tick runs a turn step, {@code false} otherwise
     */
    public boolean isTurnTick(int tick) {
        return tick % this.ticksPerTurn == 0;
    }

    /**
     * @return the ticks per turn and the latency, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "TurnSchedule[" + this.ticksPerTurn + " ticks per turn, " + this.latencyTurns + " turns in transit]";
    }
}
