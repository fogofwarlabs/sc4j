package org.fogofwarlabs.sc4j.engine.profile;

import org.jetbrains.annotations.NotNull;

/**
 * Maps durations to the buckets of the fixed log-linear histogram of a profile window: one bucket below one microsecond (2<sup>10</sup> ns),
 * {@value #SUB_BUCKETS} buckets for each power of two from there up to about one second (2<sup>30</sup> ns), and one bucket above. A
 * percentile read from it lies within one bucket, about 12 % of the duration.
 */
final class ProfileHistogramUtils {
    /**
     * The buckets of each power of two.
     */
    static final int SUB_BUCKETS = 8;

    private static final int SUB_BUCKET_BITS = 3;
    private static final int MINIMUM_EXPONENT = 10;
    private static final int MAXIMUM_EXPONENT = 30;
    private static final int PERCENT = 100;

    /**
     * The buckets of a histogram: the one below the first power of two, the buckets of the powers of two and the one above the last.
     */
    static final int BUCKETS = 1 + (MAXIMUM_EXPONENT - MINIMUM_EXPONENT) * SUB_BUCKETS + 1;

    /**
     * Returns the bucket of a duration.
     *
     * @param nanoseconds the duration in nanoseconds
     * @return the index of its bucket, from {@code 0} to {@link #BUCKETS} minus one
     */
    static int toBucket(long nanoseconds) {
        if (nanoseconds < 1L << MINIMUM_EXPONENT) {
            return 0;
        }

        int exponent = Long.SIZE - 1 - Long.numberOfLeadingZeros(nanoseconds);
        int subBucket = (int) (nanoseconds >>> exponent - SUB_BUCKET_BITS) - SUB_BUCKETS;

        return Math.min(1 + (exponent - MINIMUM_EXPONENT) * SUB_BUCKETS + subBucket, BUCKETS - 1);
    }

    /**
     * Returns the duration a percentile of a histogram reaches: the upper bound of the bucket that holds the duration at the percentile's rank,
     * at most the largest duration; the bucket below one microsecond counts as no time.
     *
     * @param histogram the counts of the buckets
     * @param count     the durations the histogram holds
     * @param maximum   the largest duration the histogram holds in nanoseconds
     * @param percent   the percentile from {@code 1} to {@code 100}
     * @return the duration in nanoseconds, {@code 0} for an empty histogram
     */
    static long findPercentile(int @NotNull [] histogram, int count, long maximum, int percent) {
        if (count == 0) {
            return 0L;
        }

        long rank = Math.max(1L, ((long) count * percent + PERCENT - 1) / PERCENT);
        long seen = 0L;

        for (int bucket = 0; bucket < histogram.length; bucket++) {
            seen += histogram[bucket];

            if (seen >= rank) {
                return bucket == 0 ? 0L : Math.min(getUpperBound(bucket), maximum);
            }
        }

        return maximum;
    }

    /**
     * Returns the upper bound of a bucket above the first.
     */
    private static long getUpperBound(int bucket) {
        if (bucket == BUCKETS - 1) {
            return Long.MAX_VALUE;
        }

        int exponent = MINIMUM_EXPONENT + (bucket - 1) / SUB_BUCKETS;
        long subBucket = (bucket - 1) % SUB_BUCKETS;

        return SUB_BUCKETS + subBucket + 1L << exponent - SUB_BUCKET_BITS;
    }


    private ProfileHistogramUtils() {
    }
}
