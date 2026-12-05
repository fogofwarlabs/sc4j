package org.fogofwarlabs.sc4j.engine.session;

import org.jetbrains.annotations.NotNull;

/**
 * Holds what a {@link NetworkSession} counted and measured up to one moment: its ticks, its current input delay and mode, its rollbacks and
 * held ticks, and the measured costs of its timeline in nanoseconds ({@link #UNKNOWN} when not measured, always for a session without
 * timeline). A turn-based session reports its turn latency as its delay, {@link InputMode#DELAY} and no rollback.
 * <p>
 * Statistics are immutable.
 */
public final class SessionStatistics {
    /**
     * The value of a cost not measured.
     */
    public static final long UNKNOWN = -1L;

    private final int tick;
    private final int confirmedTick;

    private final int inputDelay;
    private final @NotNull InputMode inputMode;

    private final int rollbackCount;
    private final int resimulatedTicks;
    private final int mispredictionCount;
    private final int heldTicks;

    private final long captureNanos;
    private final long restoreNanos;
    private final long simulationNanos;

    /**
     * Creates a {@link SessionStatistics} instance.
     *
     * @param tick               the tick the session runs next
     * @param confirmedTick      the ticks whose inputs are final
     * @param inputDelay         the current input delay of the local inputs in ticks
     * @param inputMode          the current input mode of the local machine
     * @param rollbackCount      the rollbacks so far
     * @param resimulatedTicks   the ticks run again after rollbacks so far
     * @param mispredictionCount the remote inputs so far that arrived different from their prediction
     * @param heldTicks          the ticks held so far to let the other participants catch up
     * @param captureNanos       the average time of a snapshot capture, or {@link #UNKNOWN}
     * @param restoreNanos       the average time of a snapshot restore, or {@link #UNKNOWN}
     * @param simulationNanos    the average simulation time of one tick, or {@link #UNKNOWN}
     */
    public SessionStatistics(int tick, int confirmedTick, int inputDelay, @NotNull InputMode inputMode,
                             int rollbackCount, int resimulatedTicks, int mispredictionCount, int heldTicks,
                             long captureNanos, long restoreNanos, long simulationNanos) {
        this.tick          = tick;
        this.confirmedTick = confirmedTick;

        this.inputDelay = inputDelay;
        this.inputMode  = inputMode;

        this.rollbackCount      = rollbackCount;
        this.resimulatedTicks   = resimulatedTicks;
        this.mispredictionCount = mispredictionCount;
        this.heldTicks          = heldTicks;

        this.captureNanos    = captureNanos;
        this.restoreNanos    = restoreNanos;
        this.simulationNanos = simulationNanos;
    }

    /**
     * @return the tick the session runs next
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the ticks whose inputs are final
     */
    public int getConfirmedTick() {
        return this.confirmedTick;
    }

    /**
     * @return the current input delay of the local inputs in ticks
     */
    public int getInputDelay() {
        return this.inputDelay;
    }

    /**
     * @return the current input mode of the local machine
     */
    public @NotNull InputMode getInputMode() {
        return this.inputMode;
    }

    /**
     * @return the rollbacks so far
     */
    public int getRollbackCount() {
        return this.rollbackCount;
    }

    /**
     * @return the ticks run again after rollbacks so far
     */
    public int getResimulatedTicks() {
        return this.resimulatedTicks;
    }

    /**
     * @return the remote inputs so far that arrived different from their prediction
     */
    public int getMispredictionCount() {
        return this.mispredictionCount;
    }

    /**
     * @return the ticks held so far to let the other participants catch up
     */
    public int getHeldTicks() {
        return this.heldTicks;
    }

    /**
     * @return the average time of a snapshot capture in nanoseconds, or {@link #UNKNOWN}
     */
    public long getCaptureNanos() {
        return this.captureNanos;
    }

    /**
     * @return the average time of a snapshot restore in nanoseconds, or {@link #UNKNOWN}
     */
    public long getRestoreNanos() {
        return this.restoreNanos;
    }

    /**
     * @return the average simulation time of one tick in nanoseconds, or {@link #UNKNOWN}
     */
    public long getSimulationNanos() {
        return this.simulationNanos;
    }


    /**
     * @return the statistics, for logs
     */
    @Override
    public @NotNull String toString() {
        return "SessionStatistics[tick " + this.tick + ", confirmed " + this.confirmedTick + ", " + this.inputMode + " " + this.inputDelay + ", " +
               this.rollbackCount + " rollbacks, " + this.resimulatedTicks + " ticks run again, " + this.mispredictionCount + " mispredictions, " +
               this.heldTicks + " held ticks]";
    }
}
