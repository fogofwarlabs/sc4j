package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the times of a {@link WaitingPeers} wait in milliseconds of the transport's clock. They count from the time a participant was first
 * awaited, without held time.
 * <p>
 * One overdue time holds for every participant. The drop request time and the drop time depend on the {@link ConnectionState}; a drop time of
 * {@link #NEVER} leaves the drop to a person. A participant whose connection state changes takes the times of its new state.
 */
public final class WaitingTimes {
    /**
     * The drop time of a participant that is never dropped by itself.
     */
    public static final long NEVER = -1L;

    /**
     * The standard time after which an awaited participant is overdue.
     */
    public static final long STANDARD_OVERDUE_MILLIS = 2000L;
    /**
     * The standard time from which a person may drop a connected participant.
     */
    public static final long STANDARD_CONNECTED_DROP_REQUEST_MILLIS = 20000L;
    /**
     * The standard time after which a {@link ConnectionState#CONNECTING} participant is dropped.
     */
    public static final long STANDARD_CONNECTING_DROP_MILLIS = 90000L;
    /**
     * The standard time after which a disconnected participant is dropped.
     */
    public static final long STANDARD_DISCONNECTED_DROP_MILLIS = 60000L;
    /**
     * The engine standard times. A connected participant is dropped only by a person; others may be dropped at once.
     */
    public static final @NotNull WaitingTimes STANDARD = new WaitingTimes(STANDARD_OVERDUE_MILLIS, 0L, STANDARD_DISCONNECTED_DROP_MILLIS)
            .withDropTimes(ConnectionState.CONNECTED, STANDARD_CONNECTED_DROP_REQUEST_MILLIS, NEVER)
            .withDropTimes(ConnectionState.CONNECTING, 0L, STANDARD_CONNECTING_DROP_MILLIS);

    private static void checkDropTimes(long overdueMillis, @NotNull ConnectionState state, long dropRequestMillis, long dropMillis) {
        if (dropRequestMillis < 0L || dropMillis != NEVER && (dropMillis < overdueMillis || dropMillis < dropRequestMillis)) {
            throw Exceptions.newIllegalArgumentException("Invalid {0} waiting times: drop requested from {1} ms, dropped after {2} ms, overdue after {3} ms.",
                                                         state, dropRequestMillis, dropMillis, overdueMillis);
        }
    }


    private final long overdueMillis;
    private final long @NotNull [] dropRequestMillis;
    private final long @NotNull [] dropMillis;

    /**
     * Creates a {@link WaitingTimes} instance with the same drop times for every connection state.
     *
     * @param overdueMillis     the time after which an awaited participant is overdue, {@code 0} or more
     * @param dropRequestMillis the time from which a person may drop an overdue participant, {@code 0} or more
     * @param dropMillis        the time after which an awaited participant is dropped by itself, at least the overdue and the drop request time, or {@link #NEVER}
     * @throws IllegalArgumentException if a time breaks these rules
     */
    public WaitingTimes(long overdueMillis, long dropRequestMillis, long dropMillis) {
        if (overdueMillis < 0L) {
            throw Exceptions.newIllegalArgumentException("Invalid waiting times: overdue after {0} ms.", overdueMillis);
        }

        ConnectionState[] states = ConnectionState.values();

        this.overdueMillis     = overdueMillis;
        this.dropRequestMillis = new long[states.length];
        this.dropMillis        = new long[states.length];

        for (ConnectionState state : states) {
            checkDropTimes(overdueMillis, state, dropRequestMillis, dropMillis);

            this.dropRequestMillis[state.ordinal()] = dropRequestMillis;
            this.dropMillis[state.ordinal()]        = dropMillis;
        }
    }

    private WaitingTimes(long overdueMillis, long @NotNull [] dropRequestMillis, long @NotNull [] dropMillis) {
        this.overdueMillis     = overdueMillis;
        this.dropRequestMillis = dropRequestMillis;
        this.dropMillis        = dropMillis;
    }

    /**
     * @return the time after which an awaited participant is overdue
     */
    public long getOverdueMillis() {
        return this.overdueMillis;
    }

    /**
     * @param state the state of the connection to an awaited participant
     * @return the time from which a person may drop the overdue participant
     */
    public long getDropRequestMillis(@NotNull ConnectionState state) {
        return this.dropRequestMillis[state.ordinal()];
    }

    /**
     * @param state the state of the connection to an awaited participant
     * @return the time after which the participant is dropped by itself, or {@link #NEVER}
     */
    public long getDropMillis(@NotNull ConnectionState state) {
        return this.dropMillis[state.ordinal()];
    }


    /**
     * Creates a {@link WaitingTimes} instance with these times and other drop times for one connection state.
     *
     * @param state             the connection state
     * @param dropRequestMillis the time from which a person may drop an overdue participant in the state, {@code 0} or more
     * @param dropMillis        the time after which an awaited participant in the state is dropped by itself, at least the overdue and the drop request time, or {@link #NEVER}
     * @return the created {@link WaitingTimes} instance
     * @throws IllegalArgumentException if a time breaks these rules
     */
    public @NotNull WaitingTimes withDropTimes(@NotNull ConnectionState state, long dropRequestMillis, long dropMillis) {
        checkDropTimes(this.overdueMillis, state, dropRequestMillis, dropMillis);

        long[] requests = this.dropRequestMillis.clone();
        long[] drops = this.dropMillis.clone();

        requests[state.ordinal()] = dropRequestMillis;
        drops[state.ordinal()]    = dropMillis;

        return new WaitingTimes(this.overdueMillis, requests, drops);
    }

    /**
     * @return the times, for diagnostics
     */
    @Override
    public @NotNull String toString() {
        StringBuilder builder = new StringBuilder("WaitingTimes[overdue ").append(this.overdueMillis).append(" ms");

        for (ConnectionState state : ConnectionState.values()) {
            builder.append(", ").append(state).append(" drop requested from ").append(this.getDropRequestMillis(state)).append(" ms, dropped ");

            if (this.getDropMillis(state) == NEVER) {
                builder.append("never");
            } else {
                builder.append("after ").append(this.getDropMillis(state)).append(" ms");
            }
        }

        return builder.append(']').toString();
    }
}
