package org.fogofwarlabs.sc4j.net.reliable;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;

/**
 * Estimates the round trip time to one peer and the retransmission timeout from it: the smoothed round trip and its variation take every
 * sample with the weights {@value #ROUND_TRIP_GAIN} and {@value #VARIATION_GAIN}, the timeout is the smoothed round trip plus
 * {@value #VARIATION_FACTOR} times the variation within the estimator's bounds, and a timeout that expires without progress grows by
 * {@value #BACK_OFF_FACTOR} up to the upper bound until the next sample or progress ({@link #resetBackOff()}). Before the first sample the
 * timeout is the initial one. A sample is the time from a send to its answer, taken only from a datagram that was not sent again.
 */
public final class RoundTripEstimator {
    /**
     * The round trip of an estimator without a sample.
     */
    public static final long UNKNOWN = -1L;
    /**
     * The weight of a new sample in the smoothed round trip.
     */
    public static final double ROUND_TRIP_GAIN = 0.125;
    /**
     * The weight of a new sample in the round trip's variation.
     */
    public static final double VARIATION_GAIN = 0.25;
    /**
     * The factor of the round trip's variation in the timeout.
     */
    public static final int VARIATION_FACTOR = 4;
    /**
     * The factor the timeout grows by when it expires.
     */
    public static final int BACK_OFF_FACTOR = 2;

    /**
     * The divisor of the first sample into the first variation.
     */
    private static final int HALF = 2;

    private final long minimumTimeoutMillis;
    private final long maximumTimeoutMillis;

    private boolean measured;
    private double roundTripMillis;
    private double variationMillis;

    private long measuredTimeoutMillis;
    private long timeoutMillis;

    /**
     * Creates a {@link RoundTripEstimator} instance without a sample.
     *
     * @param initialTimeoutMillis the timeout before the first sample, within the bounds
     * @param minimumTimeoutMillis the least timeout, at least {@code 1}
     * @param maximumTimeoutMillis the largest timeout, at least the least
     * @throws IllegalArgumentException if a timeout breaks these rules
     */
    public RoundTripEstimator(long initialTimeoutMillis, long minimumTimeoutMillis, long maximumTimeoutMillis) {
        if (minimumTimeoutMillis < 1L || maximumTimeoutMillis < minimumTimeoutMillis ||
            initialTimeoutMillis < minimumTimeoutMillis || initialTimeoutMillis > maximumTimeoutMillis) {
            throw Exceptions.newIllegalArgumentException("Invalid retransmission timeouts: initial {0} ms, {1} ms to {2} ms.",
                                                         initialTimeoutMillis, minimumTimeoutMillis, maximumTimeoutMillis);
        }

        this.minimumTimeoutMillis = minimumTimeoutMillis;
        this.maximumTimeoutMillis = maximumTimeoutMillis;

        this.measured        = false;
        this.roundTripMillis = 0.0;
        this.variationMillis = 0.0;

        this.measuredTimeoutMillis = initialTimeoutMillis;
        this.timeoutMillis         = initialTimeoutMillis;
    }

    /**
     * @return {@code true} if the estimator took a sample, {@code false} otherwise
     */
    public boolean isMeasured() {
        return this.measured;
    }

    /**
     * @return the smoothed round trip in milliseconds, or {@link #UNKNOWN} before the first sample
     */
    public long getRoundTripMillis() {
        return this.measured ? (long) this.roundTripMillis : UNKNOWN;
    }

    /**
     * @return the smoothed variation of the round trip in milliseconds, {@code 0} before the first sample
     */
    public long getVariationMillis() {
        return (long) this.variationMillis;
    }

    /**
     * @return the retransmission timeout in milliseconds
     */
    public long getTimeoutMillis() {
        return this.timeoutMillis;
    }


    /**
     * Takes a round trip sample into the smoothed round trip, its variation and the timeout; the timeout no longer backs off. A negative
     * sample is ignored.
     *
     * @param sampleMillis the time from a send to its answer, in milliseconds
     */
    public void addSample(long sampleMillis) {
        if (sampleMillis < 0L) {
            return;
        }

        if (!this.measured) {
            this.roundTripMillis = sampleMillis;
            this.variationMillis = sampleMillis / (double) HALF;
            this.measured        = true;
        } else {
            this.variationMillis += VARIATION_GAIN * (Math.abs(this.roundTripMillis - sampleMillis) - this.variationMillis);
            this.roundTripMillis += ROUND_TRIP_GAIN * (sampleMillis - this.roundTripMillis);
        }

        long timeout = (long) (this.roundTripMillis + VARIATION_FACTOR * this.variationMillis);

        this.measuredTimeoutMillis = Math.clamp(timeout, this.minimumTimeoutMillis, this.maximumTimeoutMillis);
        this.timeoutMillis         = this.measuredTimeoutMillis;
    }

    /**
     * Grows the timeout after it expired without progress, up to the upper bound.
     */
    public void backOff() {
        this.timeoutMillis = Math.min(this.maximumTimeoutMillis, this.timeoutMillis * BACK_OFF_FACTOR);
    }

    /**
     * Resets the timeout to the measured one after progress.
     */
    public void resetBackOff() {
        this.timeoutMillis = this.measuredTimeoutMillis;
    }
}
