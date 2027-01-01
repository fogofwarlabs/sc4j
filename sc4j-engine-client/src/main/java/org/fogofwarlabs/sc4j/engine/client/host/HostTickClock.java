package org.fogofwarlabs.sc4j.engine.client.host;

/**
 * Reads the host's millisecond tick counter, the operating system's uptime clock. The value is 32 bits wide and wraps; only unsigned
 * differences of two readings are meaningful.
 * <p>
 * {@link org.fogofwarlabs.sc4j.engine.client.platform.PlatformExtras#findTickClock} finds the platform's clock; {@link MonotonicHostTickClock}
 * counts on the Java virtual machine's clock.
 */
public interface HostTickClock {
    /**
     * Reads the tick counter.
     *
     * @return the milliseconds counter, wrapping at {@code 2^32}
     * @throws IllegalStateException if the platform call fails
     */
    int readTicks();

    /**
     * Reads how far the tick counter is ahead of an earlier reading of the same clock. On Windows x64 the earlier reading is the one the
     * operating system keeps for every program, otherwise one taken just before.
     *
     * @return the wrapped 32-bit difference in milliseconds, usually {@code 0}
     * @throws IllegalStateException if the platform call fails
     */
    default int readElapsedTicks() {
        int earlier = this.readTicks();

        return this.readTicks() - earlier;
    }
}
