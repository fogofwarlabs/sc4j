package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts;
import org.jetbrains.annotations.NotNull;

/**
 * Computes the costs of rollback mode from the measured costs of a session's timeline ({@link TimelineCosts}) and holds the session's frame
 * limit; the delay policy ({@link AdaptiveDelayPolicy}) and the snapshot interval chooser ({@link AdaptiveSnapshotInterval}) of a session read
 * the same instance.
 * <p>
 * A tick's work with a snapshot interval is a tick's run with its share of a capture: the simulation time plus the capture time divided by the
 * interval. The work of one rollback is a restore and the re-simulation of the predicted ticks plus half the interval less one tick, the expected
 * ticks between the snapshot a rollback restores and its dirty tick, each with a tick's work. The rollback frame is a tick's work and the longest
 * rollback: a restore and the re-simulation of the predicted ticks plus the interval less one tick, each with a tick's work. The restore time is
 * the measured average ({@link TimelineCosts#getRestoreNanos()}) once the warm-up restores ({@link #setWarmUpRestores}) were measured since the
 * game started, before that the estimate from the captures ({@link TimelineCosts#estimateRestoreNanos()}). The frame limit is the share of a
 * tick's time that a tick with a rollback may take ({@link #setFramePercent}). Every time is in whole nanoseconds, each division rounded down.
 * <p>
 * An instance keeps the settings of one session.
 */
public final class RollbackCostModel {
    /**
     * The frame limit of a model that sets none: the share of a tick's time that a tick with a rollback may take, in percent.
     */
    public static final int DEFAULT_FRAME_PERCENT = 100;
    /**
     * The snapshot restores a model that sets none needs measured before it uses the measured restore time instead of the estimate.
     */
    public static final int DEFAULT_WARM_UP_RESTORES = 4;

    private static final long PERCENT = 100L;

    private final @NotNull TimelineCosts costs;

    private int framePercent;
    private int warmUpRestores;

    /**
     * Creates a {@link RollbackCostModel} instance with the default frame limit and warm-up restores.
     *
     * @param costs the measured costs of the session's timeline
     */
    public RollbackCostModel(@NotNull TimelineCosts costs) {
        this.costs = costs;

        this.framePercent   = DEFAULT_FRAME_PERCENT;
        this.warmUpRestores = DEFAULT_WARM_UP_RESTORES;
    }

    /**
     * @return the measured costs of the session's timeline
     */
    public @NotNull TimelineCosts getCosts() {
        return this.costs;
    }

    /**
     * @return the share of a tick's time that a tick with a rollback may take, in percent
     */
    public int getFramePercent() {
        return this.framePercent;
    }

    /**
     * Sets the share of a tick's time that a tick with a rollback may take: the tick's own run and the longest rollback.
     *
     * @param framePercent the share in percent, at least {@code 1}
     * @throws IllegalArgumentException if the share is below {@code 1}
     */
    public void setFramePercent(int framePercent) {
        if (framePercent < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid frame limit: {0} %", framePercent);
        }

        this.framePercent = framePercent;
    }

    /**
     * @return the snapshot restores measured since the game started before the model uses the measured restore time instead of the estimate
     */
    public int getWarmUpRestores() {
        return this.warmUpRestores;
    }

    /**
     * Sets the snapshot restores measured since the game started before the model uses the measured restore time instead of the estimate.
     *
     * @param warmUpRestores the snapshot restores, {@code 0} or more
     * @throws IllegalArgumentException if the restores are negative
     */
    public void setWarmUpRestores(int warmUpRestores) {
        if (warmUpRestores < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid warm-up restores: {0}", warmUpRestores);
        }

        this.warmUpRestores = warmUpRestores;
    }

    /**
     * Returns the time of a restore: the measured average once the warm-up restores were measured, otherwise the estimate from the captures.
     *
     * @return the time in nanoseconds, {@link TimelineCosts#UNKNOWN} before the first capture without measured restores
     */
    public long getRestoreNanos() {
        boolean measured = this.costs.getRestoreCount() >= this.warmUpRestores && this.costs.getRestoreNanos() != TimelineCosts.UNKNOWN;

        return measured ? this.costs.getRestoreNanos() : this.costs.estimateRestoreNanos();
    }


    /**
     * Computes a tick's work with a snapshot interval: a tick's run with its share of a capture.
     *
     * @param interval the snapshot interval, at least {@code 1}
     * @return the work in nanoseconds; meaningful once the capture and simulation times are measured
     */
    public long computeTickWork(int interval) {
        return this.costs.getSimulationNanos() + this.costs.getCaptureNanos() / interval;
    }

    /**
     * Computes the expected work of one rollback with a snapshot interval: a restore and the re-simulation of the predicted ticks plus half the
     * interval less one tick, each with a tick's work.
     *
     * @param interval       the snapshot interval, at least {@code 1}
     * @param predictedTicks the ticks the session runs ahead of the confirmed ones
     * @return the work in nanoseconds; meaningful once the capture and simulation times are measured
     */
    public long computeRollbackWork(int interval, int predictedTicks) {
        long tickWork = this.computeTickWork(interval);

        return this.getRestoreNanos() + predictedTicks * tickWork + (interval - 1L) * tickWork / 2L;
    }

    /**
     * Computes the rollback frame with a snapshot interval: a tick's work and the longest rollback, a restore and the re-simulation of the
     * predicted ticks plus the interval less one tick, each with a tick's work.
     *
     * @param interval       the snapshot interval, at least {@code 1}
     * @param predictedTicks the ticks the session runs ahead of the confirmed ones
     * @return the frame in nanoseconds; meaningful once the capture and simulation times are measured
     */
    public long computeRollbackFrame(int interval, int predictedTicks) {
        long tickWork = this.computeTickWork(interval);

        return tickWork + this.getRestoreNanos() + predictedTicks * tickWork + (interval - 1L) * tickWork;
    }

    /**
     * Computes the frame limit: the share of a tick's time that a tick with a rollback may take.
     *
     * @param tickNanos the time of one tick in nanoseconds
     * @return the limit in nanoseconds
     */
    public long computeFrameLimit(long tickNanos) {
        return tickNanos * this.framePercent / PERCENT;
    }
}
