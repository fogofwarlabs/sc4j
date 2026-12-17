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
}
