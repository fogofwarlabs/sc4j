package org.fogofwarlabs.sc4j.engine.profile;

import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Accumulates the frames of a {@link Profile} over one report interval or one session: per section and for the whole frame the sum, the self
 * sum, the largest time and a duration histogram ({@link ProfileHistogramUtils}), per counter the sum and the largest count of a frame, and the
 * self times of the longest frame. Folding a frame in allocates nothing.
 */
final class ProfileWindow {
    private static final @NotNull String TOTAL_NAME = "total";

    private final int totalIndex;

    private final long @NotNull [] sums;
    private final long @NotNull [] selfSums;
    private final long @NotNull [] maximums;
    private final int @NotNull [] @NotNull [] histograms;

    private final long @NotNull [] counterSums;
    private final long @NotNull [] counterMaximums;

    private final long @NotNull [] worstSelf;
    private long worstTotal;

    private long startNanoseconds;
    private int frames;
    private int framesOverBudget;

    private long startGarbageCollections;
    private long startGarbageCollectionMilliseconds;

    /**
     * Creates a {@link ProfileWindow} instance with no frame.
     *
     * @param sectionCapacity the most sections
     * @param counterCapacity the most counters
     */
    ProfileWindow(int sectionCapacity, int counterCapacity) {
        this.totalIndex = sectionCapacity;

        this.sums       = new long[sectionCapacity + 1];
        this.selfSums   = new long[sectionCapacity + 1];
        this.maximums   = new long[sectionCapacity + 1];
        this.histograms = new int[sectionCapacity + 1][ProfileHistogramUtils.BUCKETS];

        this.counterSums     = new long[counterCapacity];
        this.counterMaximums = new long[counterCapacity];

        this.worstSelf  = new long[sectionCapacity];
        this.worstTotal = 0L;

        this.startNanoseconds = 0L;
        this.frames           = 0;
        this.framesOverBudget = 0;

        this.startGarbageCollections            = 0L;
        this.startGarbageCollectionMilliseconds = 0L;
    }

    /**
     * @return the clock time the window started at in nanoseconds
     */
    long getStartNanoseconds() {
        return this.startNanoseconds;
    }

    /**
     * @return the frames folded in
     */
    int getFrames() {
        return this.frames;
    }


    /**
     * Starts the window again with no frame.
     *
     * @param now                           the clock time in nanoseconds
     * @param garbageCollections            the garbage collections so far
     * @param garbageCollectionMilliseconds the time of the garbage collections so far in milliseconds
     */
    void reset(long now, long garbageCollections, long garbageCollectionMilliseconds) {
        Arrays.fill(this.sums, 0L);
        Arrays.fill(this.selfSums, 0L);
        Arrays.fill(this.maximums, 0L);

        for (int[] histogram : this.histograms) {
            Arrays.fill(histogram, 0);
        }

        Arrays.fill(this.counterSums, 0L);
        Arrays.fill(this.counterMaximums, 0L);

        Arrays.fill(this.worstSelf, 0L);
        this.worstTotal = 0L;

        this.startNanoseconds = now;
        this.frames           = 0;
        this.framesOverBudget = 0;

        this.startGarbageCollections            = garbageCollections;
        this.startGarbageCollectionMilliseconds = garbageCollectionMilliseconds;
    }

    /**
     * Folds one frame in.
     *
     * @param inclusive    the time of each section in the frame in nanoseconds
     * @param self         the self time of each section in the frame in nanoseconds
     * @param sectionCount the sections of the profile
     * @param total        the time of the whole frame in nanoseconds
     * @param counts       the count of each counter in the frame
     * @param counterCount the counters of the profile
     * @param overBudget   whether the frame's work took longer than the budget
     */
    void addFrame(long @NotNull [] inclusive, long @NotNull [] self, int sectionCount, long total,
                  long @NotNull [] counts, int counterCount,
                  boolean overBudget) {
        for (int index = 0; index < sectionCount; index++) {
            this.addTime(index, inclusive[index], self[index]);
        }

        this.addTime(this.totalIndex, total, total);

        for (int index = 0; index < counterCount; index++) {
            this.counterSums[index] += counts[index];
            this.counterMaximums[index] = Math.max(this.counterMaximums[index], counts[index]);
        }

        if (total > this.worstTotal) {
            this.worstTotal = total;

            System.arraycopy(self, 0, this.worstSelf, 0, sectionCount);
        }

        this.frames++;

        if (overBudget) {
            this.framesOverBudget++;
        }
    }

    private void addTime(int index, long nanoseconds, long selfNanoseconds) {
        this.sums[index] +=     nanoseconds;
        this.selfSums[index] += selfNanoseconds;
        this.maximums[index] = Math.max(this.maximums[index], nanoseconds);
        this.histograms[index][ProfileHistogramUtils.toBucket(nanoseconds)]++;
    }

    /**
     * Creates a {@link ProfileReport} instance of the frames folded in.
     *
     * @param profile                       the profile whose sections and counters the window holds
     * @param session                       whether the window covers a whole session
     * @param now                           the clock time in nanoseconds
     * @param budgetNanoseconds             the budget of a frame's work in nanoseconds, {@code 0} without budget
     * @param garbageCollections            the garbage collections so far
     * @param garbageCollectionMilliseconds the time of the garbage collections so far in milliseconds
     * @param notes                         the descriptions of the profile's sources
     * @return the created {@link ProfileReport} instance
     */
    @NotNull ProfileReport createReport(@NotNull Profile profile, boolean session,
                                        long now, long budgetNanoseconds,
                                        long garbageCollections, long garbageCollectionMilliseconds,
                                        @NotNull List<@NotNull ProfileNote> notes) {
        List<SectionStatistics> sections = new ArrayList<>();
        List<CounterStatistics> counters = new ArrayList<>();
        Map<ProfileSection, Long> worstSections = new LinkedHashMap<>();

        for (ProfileSection section : profile.getSections()) {
            int index = section.getIndex();

            if (this.sums[index] > 0) {
                sections.add(new SectionStatistics(section.getName(), section, this.frames, this.sums[index], this.selfSums[index],
                                                   this.maximums[index], this.histograms[index]));
            }

            if (this.worstSelf[index] > 0) {
                worstSections.put(section, this.worstSelf[index]);
            }
        }

        for (ProfileCounter counter : profile.getCounters()) {
            counters.add(new CounterStatistics(counter, this.counterSums[counter.getIndex()], this.counterMaximums[counter.getIndex()]));
        }

        SectionStatistics total = new SectionStatistics(TOTAL_NAME, null, this.frames, this.sums[this.totalIndex], this.selfSums[this.totalIndex],
                                                        this.maximums[this.totalIndex], this.histograms[this.totalIndex]);

        return new ProfileReport(profile.getLoopName(), session,
                                 now - this.startNanoseconds, this.frames, this.framesOverBudget, budgetNanoseconds,
                                 total, sections, counters,
                                 this.worstTotal, worstSections,
                                 garbageCollections - this.startGarbageCollections,
                                 garbageCollectionMilliseconds - this.startGarbageCollectionMilliseconds,
                                 notes);
    }
}
