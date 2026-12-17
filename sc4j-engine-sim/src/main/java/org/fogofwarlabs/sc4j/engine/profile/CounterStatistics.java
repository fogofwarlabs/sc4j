package org.fogofwarlabs.sc4j.engine.profile;

import org.jetbrains.annotations.NotNull;

/**
 * Holds the count of one counter over the frames of a {@link ProfileReport}: the total and the largest count of one frame.
 */
public final class CounterStatistics {
    private final @NotNull ProfileCounter counter;

    private final long total;
    private final long maximum;

    /**
     * Creates a {@link CounterStatistics} instance.
     *
     * @param counter the counter
     * @param total   the count over all frames
     * @param maximum the largest count of one frame
     */
    CounterStatistics(@NotNull ProfileCounter counter, long total, long maximum) {
        this.counter = counter;

        this.total   = total;
        this.maximum = maximum;
    }

    /**
     * @return the counter
     */
    public @NotNull ProfileCounter getCounter() {
        return this.counter;
    }

    /**
     * @return the count over all frames
     */
    public long getTotal() {
        return this.total;
    }

    /**
     * @return the largest count of one frame
     */
    public long getMaximum() {
        return this.maximum;
    }

    /**
     * @return the name of the counter with its total and, if above one, its largest count of one frame
     */
    @Override
    public @NotNull String toString() {
        String text = this.counter.getName() + " " + this.total;

        return this.maximum > 1 ? text + " (max " + this.maximum + ")" : text;
    }
}
