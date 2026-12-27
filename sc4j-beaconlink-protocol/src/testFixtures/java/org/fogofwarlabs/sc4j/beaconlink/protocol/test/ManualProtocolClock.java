package org.fogofwarlabs.sc4j.beaconlink.protocol.test;

import org.fogofwarlabs.sc4j.beaconlink.protocol.ProtocolClock;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Supplies a protocol time that only the test advances. Other threads see an advance at their next read.
 */
public final class ManualProtocolClock implements ProtocolClock {
    /**
     * The epoch millisecond a new clock starts at (a fixed day in 2027).
     */
    public static final long START_MILLIS = 1_800_000_000_000L;

    private final @NotNull AtomicLong epochMillis;

    /**
     * Creates a {@link ManualProtocolClock} instance at {@link #START_MILLIS}.
     */
    public ManualProtocolClock() {
        this.epochMillis = new AtomicLong(START_MILLIS);
    }

    /**
     * @return the current time in milliseconds since the epoch
     */
    @Override
    public long getEpochMillis() {
        return this.epochMillis.get();
    }


    /**
     * Advances the time.
     *
     * @param millis the time to add in milliseconds
     */
    public void advance(long millis) {
        this.epochMillis.addAndGet(millis);
    }
}
