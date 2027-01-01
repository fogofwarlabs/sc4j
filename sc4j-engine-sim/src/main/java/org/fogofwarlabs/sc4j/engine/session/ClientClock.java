package org.fogofwarlabs.sc4j.engine.session;

import java.util.concurrent.TimeUnit;

/**
 * Holds the client time of a {@link SimulationControl}: it follows the host time at a constant offset, or it is held and changes only through
 * {@link #advance} and {@link #holdAtNextStart}. It never decreases while the host time does not.
 */
final class ClientClock {
    /**
     * The start time of a held game is a multiple of this time.
     */
    private static final long START_INTERVAL_MILLIS = 600_000L;

    private long hostTime;
    private long offset;

    private boolean held;
    private long heldMicroseconds;

    /**
     * Creates a {@link ClientClock} instance whose client time is the host time.
     */
    ClientClock() {
        this.hostTime = 0L;
        this.offset   = 0L;

        this.held             = false;
        this.heldMicroseconds = 0L;
    }

    /**
     * Returns the client time at a host time.
     *
     * @param hostTime the host time in milliseconds
     * @return the client time in milliseconds, the same for every host time while the clock is held
     */
    long getTime(long hostTime) {
        return this.held ? TimeUnit.MICROSECONDS.toMillis(this.heldMicroseconds) : hostTime + this.offset;
    }

    /**
     * @return the host time of the frame in milliseconds
     */
    long getHostTime() {
        return this.hostTime;
    }

    /**
     * Sets the host time of the frame, from which the clock is held and released.
     *
     * @param hostTime the host time in milliseconds
     */
    void setHostTime(long hostTime) {
        this.hostTime = hostTime;
    }

    /**
     * @return {@code true} if the client time is held, {@code false} otherwise
     */
    boolean isHeld() {
        return this.held;
    }


    /**
     * Holds the client time at its current value. Does nothing if it is held.
     */
    void hold() {
        if (!this.held) {
            this.heldMicroseconds = TimeUnit.MILLISECONDS.toMicros(this.getTime(this.hostTime));
            this.held             = true;
        }
    }

    /**
     * Holds the client time at the next multiple of {@value #START_INTERVAL_MILLIS} ms above its current value.
     */
    void holdAtNextStart() {
        long start = (this.getTime(this.hostTime) / START_INTERVAL_MILLIS + 1L) * START_INTERVAL_MILLIS;

        this.heldMicroseconds = TimeUnit.MILLISECONDS.toMicros(start);
        this.held             = true;
    }

    /**
     * Makes the client time follow the host time from its current value. Does nothing if it is not held.
     */
    void release() {
        if (this.held) {
            this.offset = this.getTime(this.hostTime) - this.hostTime;
            this.held   = false;
        }
    }

    /**
     * Adds a time to the held client time.
     *
     * @param microseconds the time in microseconds
     */
    void advance(long microseconds) {
        this.heldMicroseconds += microseconds;
    }
}
