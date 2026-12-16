package org.fogofwarlabs.sc4j.engine.profile;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the times of one section, or of the whole frame, over the frames of a {@link ProfileReport}: the total, the self time, the largest time
 * of a frame and a histogram of the times per frame for the percentiles. A frame in which the section did not run counts with no time.
 */
public final class SectionStatistics {
    private static final int MAXIMUM_PERCENT = 100;

    private final @NotNull String name;
    private final @Nullable ProfileSection section;

    private final int frames;
    private final long totalNanoseconds;
    private final long selfNanoseconds;
    private final long maximumNanoseconds;
    private final int @NotNull [] histogram;

    /**
     * Creates a {@link SectionStatistics} instance.
     *
     * @param name               the name of the section, or {@code "total"} for the whole frame
     * @param section            the section, or {@code null} for the whole frame
     * @param frames             the frames the statistics cover
     * @param totalNanoseconds   the section's time over all frames in nanoseconds
     * @param selfNanoseconds    the section's self time over all frames in nanoseconds
     * @param maximumNanoseconds the largest time of one frame in nanoseconds
     * @param histogram          the counts of the frames per duration bucket, copied
     */
    SectionStatistics(@NotNull String name, @Nullable ProfileSection section,
                      int frames, long totalNanoseconds, long selfNanoseconds, long maximumNanoseconds, int @NotNull [] histogram) {
        this.name    = name;
        this.section = section;

        this.frames             = frames;
        this.totalNanoseconds   = totalNanoseconds;
        this.selfNanoseconds    = selfNanoseconds;
        this.maximumNanoseconds = maximumNanoseconds;
        this.histogram          = histogram.clone();
    }

    /**
     * @return the name of the section, or {@code "total"} for the whole frame
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the section, or {@code null} for the whole frame
     */
    public @Nullable ProfileSection getSection() {
        return this.section;
    }

    /**
     * @return the frames the statistics cover
     */
    public int getFrames() {
        return this.frames;
    }

    /**
     * @return the section's time over all frames in nanoseconds
     */
    public long getTotalNanoseconds() {
        return this.totalNanoseconds;
    }

    /**
     * @return the section's average time per frame in nanoseconds, {@code 0} without frames
     */
    public long getAverageNanoseconds() {
        return this.frames == 0 ? 0L : this.totalNanoseconds / this.frames;
    }

    /**
     * @return the section's average self time per frame in nanoseconds: its time less the time of the sections inside it, {@code 0} without frames
     */
    public long getAverageSelfNanoseconds() {
        return this.frames == 0 ? 0L : this.selfNanoseconds / this.frames;
    }

    /**
     * @return the largest time of one frame in nanoseconds
     */
    public long getMaximumNanoseconds() {
        return this.maximumNanoseconds;
    }

    /**
     * Returns the time per frame that a share of the frames stays within, read from the histogram: the upper bound of the bucket that holds the
     * percentile, at most the largest time. Times below one microsecond count as none.
     *
     * @param percent the share of the frames in percent, from {@code 1} to {@code 100}
     * @return the time in nanoseconds, {@code 0} without frames
     * @throws IllegalArgumentException if the share is not from {@code 1} to {@code 100}
     */
    public long getPercentileNanoseconds(int percent) {
        if (percent < 1 || percent > MAXIMUM_PERCENT) {
            throw Exceptions.newIllegalArgumentException("Invalid percentile: {0}", percent);
        }

        return ProfileHistogramUtils.findPercentile(this.histogram, this.frames, this.maximumNanoseconds, percent);
    }

    /**
     * @return the name with the average, {@value ProfileReport#REPORTED_PERCENTILE}th percentile and largest time per frame in milliseconds
     */
    @Override
    public @NotNull String toString() {
        return this.name + " " + ProfileReport.formatTimes(this);
    }
}
