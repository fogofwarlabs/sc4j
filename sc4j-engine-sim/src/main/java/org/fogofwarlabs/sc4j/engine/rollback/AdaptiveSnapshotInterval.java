package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.TimeUnit;

/**
 * Chooses the snapshot interval of a rollback session's timeline from what the timeline measured: the interval with the least expected time
 * per tick for the snapshot captures and for the ticks a rollback re-simulates before its dirty tick.
 * <p>
 * Every {@value #EVALUATION_MILLIS} ms of game time it adds the captures before new ticks ({@link TimelineCosts#getNewTickCaptureCount()}), the
 * restores and the re-simulated ticks of the timeline since the previous evaluation to the counts since the interval last changed; the counts are
 * halved every {@value #WINDOW_EVALUATIONS} evaluations, so the recent ones weigh more. A capture takes the average capture time and a tick the
 * average simulation time ({@link TimelineCosts}). Captures happen about once per interval, and a rollback restores the nearest snapshot at or
 * before its dirty tick, so a longer interval re-simulates about half an interval more ticks per rollback. For an interval {@code k} and the
 * current interval {@code c}, the expected time of the counted spans is
 * <pre>
 * captures * c / k * capture time + (re-simulated ticks + restores * (k - c) / 2) * simulation time
 * </pre>
 * The choice is the interval with the least expected time from {@code 1} up to the maximum interval ({@link #setMaximumInterval}) whose
 * rollback frame ({@link RollbackCostModel#computeRollbackFrame}) fits in the session's frame limit ({@link RollbackCostModel#setFramePercent}),
 * of equal times the one nearest the current interval. The predicted ticks of the frame are the re-simulated ticks per restore less half the
 * current interval less one, rounded up to whole ticks, at least the ticks the timeline runs ahead of the confirmed ones. If no interval fits,
 * the choice is the interval of the shortest rollback frame among those whose tick work ({@link RollbackCostModel#computeTickWork}) fits in a
 * tick's time, or without such an interval the interval of the least tick work. The choice replaces the current interval if its expected time
 * is at least {@value #CHANGE_PERCENT} % less, or if the current interval does not fit. Without counted captures and restores every expected time
 * is {@code 0}, so a fitting interval stays and one that does not fit gives way to the nearest fitting one. Captures that take little time
 * against the re-simulated ticks keep the interval at {@code 1}.
 * <p>
 * An instance keeps the state of one session.
 */
public final class AdaptiveSnapshotInterval {
    /**
     * The game time between two evaluations, in milliseconds.
     */
    public static final long EVALUATION_MILLIS = 2000L;
    /**
     * The maximum interval of a chooser that sets none.
     */
    public static final int DEFAULT_MAXIMUM_INTERVAL = 8;
    /**
     * The evaluations after which the counts are halved.
     */
    public static final int WINDOW_EVALUATIONS = 8;
    /**
     * The share by which the expected time of a new interval must be less than that of the current one, in percent.
     */
    public static final int CHANGE_PERCENT = 10;

    private static final double PERCENT = 100.0;

    private static final int NOT_STARTED = -1;

    private final @NotNull RollbackCostModel costModel;

    private int maximumInterval;

    private int spanTick;
    private long spanCaptures;
    private long spanRestores;
    private long spanResimulatedTicks;

    private double captures;
    private double restores;
    private double resimulatedTicks;
    private int evaluations;

    /**
     * Creates an {@link AdaptiveSnapshotInterval} instance with the default maximum interval and no counts.
     *
     * @param costModel the costs of rollback mode of the session's timeline, with the session's frame limit
     */
    public AdaptiveSnapshotInterval(@NotNull RollbackCostModel costModel) {
        this.costModel = costModel;

        this.maximumInterval = DEFAULT_MAXIMUM_INTERVAL;

        this.spanTick             = NOT_STARTED;
        this.spanCaptures         = 0L;
        this.spanRestores         = 0L;
        this.spanResimulatedTicks = 0L;

        this.resetCounts();
    }

    /**
     * @return the longest interval the chooser takes
     */
    public int getMaximumInterval() {
        return this.maximumInterval;
    }

    /**
     * Sets the longest interval the chooser takes.
     *
     * @param maximumInterval the interval, at least {@code 1}
     * @throws IllegalArgumentException if the interval is below {@code 1}
     */
    public void setMaximumInterval(int maximumInterval) {
        if (maximumInterval < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid maximum snapshot interval: {0}", maximumInterval);
        }

        this.maximumInterval = maximumInterval;
    }


    /**
     * Takes what the session's timeline measured and returns the interval of its next captures. Evaluates once {@value #EVALUATION_MILLIS} ms
     * of game time passed since the previous evaluation, the first call only starts counting; every other call keeps the timeline's interval.
     *
     * @param presentTick   the present tick of the timeline
     * @param confirmedTick the ticks of the timeline whose inputs are final
     * @param tickRate      the current tick rate
     * @return the interval, the timeline's current one to keep it
     */
    public int choose(int presentTick, int confirmedTick, @NotNull TickRate tickRate) {
        TimelineCosts costs = this.costModel.getCosts();
        int current = costs.getSnapshotInterval();

        if (this.spanTick == NOT_STARTED) {
            this.startSpan(presentTick);

            return current;
        }

        long evaluationTicks = Math.max(1L, tickRate.toTicks(TimeUnit.MILLISECONDS.toMicros(EVALUATION_MILLIS)));

        if (presentTick - this.spanTick < evaluationTicks) {
            return current;
        }

        this.count(costs.getNewTickCaptureCount() - this.spanCaptures, costs.getRestoreCount() - this.spanRestores,
                   costs.getResimulatedTicks() - this.spanResimulatedTicks);
        this.startSpan(presentTick);

        if (costs.getCaptureNanos() == TimelineCosts.UNKNOWN || costs.getSimulationNanos() == TimelineCosts.UNKNOWN) {
            return current;
        }

        int aheadTicks = Math.max(0, presentTick - confirmedTick);
        int chosen = this.chooseInterval(current, aheadTicks, tickRate.toNanoseconds(1L));

        if (chosen != current) {
            this.resetCounts();
        }

        return chosen;
    }

    /**
     * Adds the measurements of one span to the counts, halving the counts first every {@value #WINDOW_EVALUATIONS} evaluations.
     */
    private void count(long captures, long restores, long resimulatedTicks) {
        if (this.evaluations == WINDOW_EVALUATIONS) {
            this.captures /= 2.0;
            this.restores /= 2.0;
            this.resimulatedTicks /= 2.0;
            this.evaluations = 0;
        }

        this.captures += captures;
        this.restores += restores;
        this.resimulatedTicks += resimulatedTicks;
        this.evaluations++;
    }

    /**
     * Chooses the interval from the counts and the cost model, the current one to keep it.
     */
    private int chooseInterval(int current, int aheadTicks, long tickNanos) {
        int predictedTicks = aheadTicks;

        if (this.restores > 0.0) {
            predictedTicks = Math.max(predictedTicks, (int) Math.ceil(this.resimulatedTicks / this.restores - (current - 1) / 2.0));
        }

        long frameLimit = this.costModel.computeFrameLimit(tickNanos);
        int best = 0;
        double bestTime = 0.0;
        int unfitting = 1;

        for (int interval = 1; interval <= this.maximumInterval; interval++) {
            if (this.isBetterUnfitting(interval, unfitting, predictedTicks, tickNanos)) {
                unfitting = interval;
            }

            if (this.costModel.computeRollbackFrame(interval, predictedTicks) > frameLimit) {
                continue;
            }

            double time = this.computeTime(interval, current);

            if (best == 0 || time < bestTime || time == bestTime && Math.abs(interval - current) < Math.abs(best - current)) {
                best     = interval;
                bestTime = time;
            }
        }

        if (best == 0) {
            return unfitting;
        }

        boolean fits = current <= this.maximumInterval && this.costModel.computeRollbackFrame(current, predictedTicks) <= frameLimit;

        if (!fits) {
            return best;
        }

        double currentTime = this.computeTime(current, current);

        return bestTime < currentTime && bestTime <= currentTime * (1.0 - CHANGE_PERCENT / PERCENT) ? best : current;
    }

    /**
     * Tests whether an interval is a better choice than another when no rollback frame fits: an interval whose tick work fits in a tick's time
     * before one whose tick work does not, then the shorter rollback frame among those whose tick work fits, otherwise the smaller tick work.
     */
    private boolean isBetterUnfitting(int interval, int other, int predictedTicks, long tickNanos) {
        long tickWork = this.costModel.computeTickWork(interval);
        long otherTickWork = this.costModel.computeTickWork(other);
        boolean steady = tickWork <= tickNanos;

        if (steady != otherTickWork <= tickNanos) {
            return steady;
        }

        if (!steady) {
            return tickWork < otherTickWork;
        }

        return this.costModel.computeRollbackFrame(interval, predictedTicks) < this.costModel.computeRollbackFrame(other, predictedTicks);
    }

    /**
     * Returns the expected time of the counted spans with an interval, from the counts under the current interval.
     */
    private double computeTime(int interval, int current) {
        TimelineCosts costs = this.costModel.getCosts();
        double captureTime = this.captures * current / interval * costs.getCaptureNanos();
        double expectedTicks = Math.max(0.0, this.resimulatedTicks + this.restores * (interval - current) / 2.0);

        return captureTime + expectedTicks * costs.getSimulationNanos();
    }

    /**
     * Starts a span at the present tick and the timeline's counts.
     */
    private void startSpan(int presentTick) {
        TimelineCosts costs = this.costModel.getCosts();

        this.spanTick             = presentTick;
        this.spanCaptures         = costs.getNewTickCaptureCount();
        this.spanRestores         = costs.getRestoreCount();
        this.spanResimulatedTicks = costs.getResimulatedTicks();
    }

    /**
     * Drops the counts, which hold the measurements under another interval.
     */
    private void resetCounts() {
        this.captures         = 0.0;
        this.restores         = 0.0;
        this.resimulatedTicks = 0.0;
        this.evaluations      = 0;
    }
}
