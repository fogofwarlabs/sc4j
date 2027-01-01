package org.fogofwarlabs.sc4j.engine.client.host;

/**
 * Counts milliseconds of the Java virtual machine's monotonic clock as a wrapping 32-bit tick counter, for a platform without a tick clock of
 * its own.
 */
public final class MonotonicHostTickClock implements HostTickClock {
    private static final long NANOS_PER_MILLI = 1_000_000L;

    /**
     * Creates a {@link MonotonicHostTickClock} instance.
     */
    public MonotonicHostTickClock() {
    }

    /**
     * Reads the tick counter.
     *
     * @return the milliseconds counter, wrapping at {@code 2^32}
     */
    @Override
    public int readTicks() {
        return (int) (System.nanoTime() / NANOS_PER_MILLI);
    }
}
