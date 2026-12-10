package org.fogofwarlabs.sc4j.net;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.util.Random;

/**
 * Holds the conditions of one direction of a simulated link: the one-way latency every datagram takes, the most time a datagram takes on top
 * of it (jitter, which also reorders datagrams) and the share of datagrams lost. An {@link InMemoryDatagramNetwork} with a clock applies them
 * per pair of endpoints and direction.
 */
public final class LinkConditions {
    /**
     * The most a share of lost datagrams can be, in percent.
     */
    public static final int MAXIMUM_LOSS_PERCENT = 100;
    /**
     * The transit time of a lost datagram ({@link #chooseTransitMillis}).
     */
    public static final long LOST = -1L;

    /**
     * The conditions of a perfect link: no latency, no jitter, no loss.
     */
    public static final @NotNull LinkConditions NONE = new LinkConditions(0L, 0L, 0);
    /**
     * The conditions of a broken link: every datagram is lost.
     */
    public static final @NotNull LinkConditions BROKEN = new LinkConditions(0L, 0L, MAXIMUM_LOSS_PERCENT);

    private final long latencyMillis;
    private final long jitterMillis;
    private final int lossPercent;

    /**
     * Creates a {@link LinkConditions} instance.
     *
     * @param latencyMillis the one-way time every datagram takes, {@code 0} or more
     * @param jitterMillis  the most time a datagram takes on top of the latency, {@code 0} or more
     * @param lossPercent   the share of datagrams lost, {@code 0} to {@value #MAXIMUM_LOSS_PERCENT}
     * @throws IllegalArgumentException if a value is out of its range
     */
    public LinkConditions(long latencyMillis, long jitterMillis, int lossPercent) {
        if (latencyMillis < 0L || jitterMillis < 0L || lossPercent < 0 || lossPercent > MAXIMUM_LOSS_PERCENT) {
            throw Exceptions.newIllegalArgumentException("Invalid link: {0} ms latency, {1} ms jitter, {2}% loss.",
                                                         latencyMillis, jitterMillis, lossPercent);
        }

        this.latencyMillis = latencyMillis;
        this.jitterMillis  = jitterMillis;
        this.lossPercent   = lossPercent;
    }

    /**
     * @return the one-way time every datagram takes in milliseconds
     */
    public long getLatencyMillis() {
        return this.latencyMillis;
    }

    /**
     * @return the most time a datagram takes on top of the latency in milliseconds
     */
    public long getJitterMillis() {
        return this.jitterMillis;
    }

    /**
     * @return the share of datagrams lost, in percent
     */
    public int getLossPercent() {
        return this.lossPercent;
    }

    /**
     * @return {@code true} if a datagram may take time on the link, {@code false} if every datagram that is not lost arrives at once
     */
    public boolean isDelayed() {
        return this.latencyMillis > 0L || this.jitterMillis > 0L;
    }


    /**
     * Chooses the time one datagram takes on the link: it is lost by the loss share, otherwise it takes the latency plus a random part of the
     * jitter. The choice takes one value from the random source, and a second one if the link has jitter and the datagram is not lost.
     *
     * @param random the random source of the link's choices
     * @return the time in milliseconds, or {@link #LOST}
     */
    public long chooseTransitMillis(@NotNull Random random) {
        if (random.nextInt(MAXIMUM_LOSS_PERCENT) < this.lossPercent) {
            return LOST;
        }

        long jitter = this.jitterMillis > 0L ? random.nextLong(this.jitterMillis + 1L) : 0L;

        return this.latencyMillis + jitter;
    }

    /**
     * @return the conditions, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        return "LinkConditions[" + this.latencyMillis + " ms latency, " + this.jitterMillis + " ms jitter, " + this.lossPercent + "% loss]";
    }
}
