package org.fogofwarlabs.sc4j.engine.client.render.image;

import org.fogofwarlabs.sc4j.engine.client.render.GpuTimestamps;

/**
 * Holds the {@link GpuTimestamps} of an {@link ImageGraphicsDevice}: every slot is available and reads {@code 0}.
 */
final class ImageTimestamps implements GpuTimestamps {
    private final int count;

    /**
     * Creates an {@link ImageTimestamps} instance.
     *
     * @param count the number of timestamp slots
     */
    ImageTimestamps(int count) {
        this.count = count;
    }

    /**
     * @return the number of timestamp slots
     */
    @Override
    public int getCount() {
        return this.count;
    }

    /**
     * Records a timestamp in a slot after the commands submitted so far: a software device records none.
     *
     * @param index the slot, from {@code 0} below {@link #getCount()}
     */
    @Override
    public void write(int index) {
    }

    /**
     * Checks whether the timestamp of a slot is ready to read without waiting.
     *
     * @param index the slot, from {@code 0} below {@link #getCount()}
     * @return {@code true}: every slot reads at once
     */
    @Override
    public boolean isAvailable(int index) {
        return true;
    }

    /**
     * Reads the timestamp of a slot.
     *
     * @param index the slot, from {@code 0} below {@link #getCount()}
     * @return {@code 0}
     */
    @Override
    public long read(int index) {
        return 0;
    }


    /**
     * Disposes resources: a software device has no timestamp slots. Closing again does nothing.
     */
    @Override
    public void close() {
    }
}
