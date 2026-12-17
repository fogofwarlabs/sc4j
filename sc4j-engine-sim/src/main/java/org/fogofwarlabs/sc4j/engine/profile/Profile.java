package org.fogofwarlabs.sc4j.engine.profile;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * Measures the frames of one loop, such as a client's frame loop or a headless replay run: the time of each frame and of its named sections
 * ({@link ProfileSection}), the counts of its counters ({@link ProfileCounter}) and what its sources add ({@link ProfileSource}).
 * <p>
 * The loop calls {@link #beginFrame()} and {@link #endFrame()} around each frame; a frame that should not count ends with
 * {@link #cancelFrame()}. A section's time is the sum of its {@link ProfileSection#begin()}/{@link ProfileSection#end()} stretches in the frame
 * plus the time added to it; open sections form a stack, so a section's self time leaves out the sections that ran inside it. A frame is over
 * the budget when its time less the idle section's ({@link #setIdleSection}) is above the budget ({@link #setBudget}), else above the tick
 * budget ({@link #setTickBudget}) without one.
 * <p>
 * While a session runs ({@link #startSession()} to {@link #endSession()}) the profile folds each frame into the report interval and the session;
 * when the interval is over it logs the report as one {@code PROFILE} message of several lines ({@link ProfileReport#format()}) if the interval
 * had frames, and the session's end logs one {@code SESSION PROFILE} message. Outside a session no report is made; the moving averages
 * ({@link ProfileSection#getRecentNanoseconds()}, {@link #getRecentFrameNanoseconds()}) follow every frame. The garbage collections are read
 * once per report.
 * <p>
 * A profile holds at most {@value #MAXIMUM_SECTIONS} sections and {@value #MAXIMUM_COUNTERS} counters. Measuring a frame allocates nothing. It
 * is used from the thread of its loop, the one that begins its frames, except {@link #getLastReport()}, which any thread may read.
 */
public final class Profile {
    /**
     * The most sections of a profile.
     */
    public static final int MAXIMUM_SECTIONS = 32;
    /**
     * The most counters of a profile.
     */
    public static final int MAXIMUM_COUNTERS = 32;
    /**
     * The report interval of a client loop.
     */
    public static final @NotNull Duration DEFAULT_REPORT_INTERVAL = Duration.ofSeconds(10);

    private static final @NotNull Logger LOGGER = Logger.of(Profile.class);

    /**
     * The weight of the moving averages: a frame moves an average by its difference divided by this.
     */
    private static final int RECENT_WEIGHT = 16;

    /**
     * Tests whether a section lies within another section, directly or through its parents.
     */
    private static boolean isWithin(@NotNull ProfileSection section, @NotNull ProfileSection ancestor) {
        for (ProfileSection parent = section.getParent(); parent != null; parent = parent.getParent()) {
            if (parent == ancestor) {
                return true;
            }
        }

        return false;
    }


    private final @NotNull String loopName;
    private final long reportIntervalNanoseconds;
    private final @NotNull LongSupplier clock;

    private final @NotNull ProfileSection @NotNull [] sections;
    private final @NotNull List<@NotNull ProfileSection> orderedSections;
    private final @NotNull List<@NotNull ProfileSection> orderedSectionView;
    private int sectionCount;

    private final @NotNull List<@NotNull ProfileCounter> counters;
    private final @NotNull List<@NotNull ProfileCounter> counterView;

    private final @NotNull List<@NotNull ProfileSource> sources;

    private long budgetNanoseconds;
    private long tickBudgetNanoseconds;
    private @Nullable ProfileSection idleSection;

    private final int @NotNull [] stackSections;
    private final long @NotNull [] stackStarts;
    private final long @NotNull [] stackChildren;
    private int depth;

    private @NotNull Thread owner;
    private boolean frameOpen;
    private long frameStart;
    private final long @NotNull [] frameInclusive;
    private final long @NotNull [] frameSelf;
    private final long @NotNull [] frameCounts;

    private final long @NotNull [] recentNanoseconds;
    private long recentFrameNanoseconds;

    private final @NotNull ProfileWindow window;
    private final @NotNull ProfileWindow sessionWindow;
    private boolean sessionRunning;

    private final @NotNull List<@NotNull GarbageCollectorMXBean> collectors;
    private long garbageCollections;
    private long garbageCollectionMilliseconds;

    private volatile @Nullable ProfileReport lastReport;

    /**
     * Creates a {@link Profile} instance on the Java virtual machine's monotonic clock, without sections, counters, sources and budget.
     *
     * @param loopName       the name of the loop in the reports, such as {@code "client"}
     * @param reportInterval the time between two reports while a session runs
     * @throws IllegalArgumentException if the report interval is not positive
     */
    public Profile(@NotNull String loopName, @NotNull Duration reportInterval) {
        this(loopName, reportInterval, System::nanoTime);
    }

    /**
     * Creates a {@link Profile} instance without sections, counters, sources and budget.
     *
     * @param loopName       the name of the loop in the reports, such as {@code "client"}
     * @param reportInterval the time between two reports while a session runs
     * @param clock          the monotonic clock in nanoseconds
     * @throws IllegalArgumentException if the report interval is not positive
     */
    public Profile(@NotNull String loopName, @NotNull Duration reportInterval, @NotNull LongSupplier clock) {
        if (reportInterval.isNegative() || reportInterval.isZero()) {
            throw Exceptions.newIllegalArgumentException("Invalid report interval: {0}", reportInterval);
        }

        this.loopName                  = loopName;
        this.reportIntervalNanoseconds = reportInterval.toNanos();
        this.clock                     = clock;

        this.sections           = new ProfileSection[MAXIMUM_SECTIONS];
        this.orderedSections    = new ArrayList<>();
        this.orderedSectionView = Collections.unmodifiableList(this.orderedSections);
        this.sectionCount       = 0;

        this.counters    = new ArrayList<>();
        this.counterView = Collections.unmodifiableList(this.counters);

        this.sources = new ArrayList<>();

        this.budgetNanoseconds     = 0L;
        this.tickBudgetNanoseconds = 0L;
        this.idleSection           = null;

        this.stackSections = new int[MAXIMUM_SECTIONS];
        this.stackStarts   = new long[MAXIMUM_SECTIONS];
        this.stackChildren = new long[MAXIMUM_SECTIONS];
        this.depth         = 0;

        this.owner          = Thread.currentThread();
        this.frameOpen      = false;
        this.frameStart     = 0L;
        this.frameInclusive = new long[MAXIMUM_SECTIONS];
        this.frameSelf      = new long[MAXIMUM_SECTIONS];
        this.frameCounts    = new long[MAXIMUM_COUNTERS];

        this.recentNanoseconds      = new long[MAXIMUM_SECTIONS];
        this.recentFrameNanoseconds = 0L;

        this.window         = new ProfileWindow(MAXIMUM_SECTIONS, MAXIMUM_COUNTERS);
        this.sessionWindow  = new ProfileWindow(MAXIMUM_SECTIONS, MAXIMUM_COUNTERS);
        this.sessionRunning = false;

        this.collectors                    = ManagementFactory.getGarbageCollectorMXBeans();
        this.garbageCollections            = 0L;
        this.garbageCollectionMilliseconds = 0L;

        this.lastReport = null;
    }

    /**
     * @return the name of the loop in the reports
     */
    public @NotNull String getLoopName() {
        return this.loopName;
    }

    /**
     * @return the time between two reports while a session runs
     */
    public @NotNull Duration getReportInterval() {
        return Duration.ofNanos(this.reportIntervalNanoseconds);
    }

    /**
     * @return the sections, parents before their children and children in the order they were added
     */
    public @NotNull List<@NotNull ProfileSection> getSections() {
        return this.orderedSectionView;
    }

    /**
     * @return the counters in the order they were added
     */
    public @NotNull List<@NotNull ProfileCounter> getCounters() {
        return this.counterView;
    }

    /**
     * @return the budget of a frame's work in nanoseconds, {@code 0} without budget
     */
    public long getBudgetNanoseconds() {
        return this.budgetNanoseconds;
    }

    /**
     * Sets the budget of a frame's work, such as the frame time of the frame limit.
     *
     * @param budgetNanoseconds the budget in nanoseconds, {@code 0} or less for none
     */
    public void setBudget(long budgetNanoseconds) {
        this.budgetNanoseconds = Math.max(0L, budgetNanoseconds);
    }

    /**
     * @return the budget of a frame's work while the profile has no budget ({@link #setBudget}) in nanoseconds, {@code 0} for none
     */
    public long getTickBudgetNanoseconds() {
        return this.tickBudgetNanoseconds;
    }

    /**
     * Sets the budget of a frame's work while the profile has no budget ({@link #setBudget}): the duration of a tick of the paced game.
     *
     * @param tickBudgetNanoseconds the budget in nanoseconds, {@code 0} or less for none
     */
    public void setTickBudget(long tickBudgetNanoseconds) {
        this.tickBudgetNanoseconds = Math.max(0L, tickBudgetNanoseconds);
    }

    /**
     * @return the section whose time is no work, such as the wait for the next frame, or {@code null} if all of a frame is work
     */
    public @Nullable ProfileSection getIdleSection() {
        return this.idleSection;
    }

    /**
     * Sets the section whose time is no work: a frame's work, compared with the budget, is its time less the time of this section.
     *
     * @param idleSection a section of this profile, or {@code null} if all of a frame is work
     */
    public void setIdleSection(@Nullable ProfileSection idleSection) {
        this.idleSection = idleSection;
    }

    /**
     * @return {@code true} if a session runs and the profile makes reports, {@code false} otherwise
     */
    public boolean isSessionRunning() {
        return this.sessionRunning;
    }

    /**
     * @return the last report of an interval or a session, or {@code null} before the first; any thread may read it
     */
    public @Nullable ProfileReport getLastReport() {
        return this.lastReport;
    }

    /**
     * @return the moving average of the frame time in nanoseconds, over all frames, also outside sessions
     */
    public long getRecentFrameNanoseconds() {
        return this.recentFrameNanoseconds;
    }

    /**
     * Reads the profile's clock.
     *
     * @return the clock time in nanoseconds
     */
    long readClock() {
        return this.clock.getAsLong();
    }

    /**
     * Returns the moving average of a section's time per frame.
     *
     * @param section a section of this profile
     * @return the average in nanoseconds
     */
    long getRecentNanoseconds(@NotNull ProfileSection section) {
        return this.recentNanoseconds[section.getIndex()];
    }


    /**
     * Finds a section by its name.
     *
     * @param name the name of the section
     * @return the section, or {@code null} if the profile has no section of the name
     */
    public @Nullable ProfileSection findSection(@NotNull String name) {
        for (int index = 0; index < this.sectionCount; index++) {
            if (this.sections[index].getName().equals(name)) {
                return this.sections[index];
            }
        }

        return null;
    }

    /**
     * Adds a section of the whole frame, or returns the one of the same name.
     *
     * @param name the name of the section in the reports
     * @return the section
     * @throws IllegalArgumentException if the profile has a section of the name inside another section
     * @throws IllegalStateException    if the profile has {@value #MAXIMUM_SECTIONS} sections
     */
    public @NotNull ProfileSection addSection(@NotNull String name) {
        return this.addSection(name, null);
    }

    /**
     * Adds a section whose time lies within another section's time, or returns the one of the same name. The reports list a section after its
     * parent and the parent's earlier children.
     *
     * @param name   the name of the section in the reports
     * @param parent a section of this profile whose time contains the new section's time, or {@code null} for a section of the whole frame
     * @return the section
     * @throws IllegalArgumentException if the parent belongs to another profile or the profile has a section of the name with another parent
     * @throws IllegalStateException    if the profile has {@value #MAXIMUM_SECTIONS} sections
     */
    public @NotNull ProfileSection addSection(@NotNull String name, @Nullable ProfileSection parent) {
        ProfileSection existing = this.findSection(name);

        if (existing != null) {
            if (existing.getParent() != parent) {
                throw Exceptions.newIllegalArgumentException("The section {0} lies within {1}.", name, existing.getParent());
            }

            return existing;
        }

        if (parent != null && (parent.getIndex() >= this.sectionCount || this.sections[parent.getIndex()] != parent)) {
            throw Exceptions.newIllegalArgumentException("The section {0} belongs to another profile.", parent);
        }

        if (this.sectionCount == MAXIMUM_SECTIONS) {
            throw Exceptions.newIllegalStateException("A profile holds at most {0} sections: {1}", MAXIMUM_SECTIONS, name);
        }

        ProfileSection section = new ProfileSection(this, name, parent, this.sectionCount);

        this.sections[this.sectionCount++] = section;
        this.orderedSections.add(this.findInsertionIndex(parent), section);

        return section;
    }

    /**
     * Returns the index in the ordered sections after the parent and all sections within it, or the end for a section of the whole frame.
     */
    private int findInsertionIndex(@Nullable ProfileSection parent) {
        if (parent == null) {
            return this.orderedSections.size();
        }

        int index = this.orderedSections.indexOf(parent) + 1;

        while (index < this.orderedSections.size() && isWithin(this.orderedSections.get(index), parent)) {
            index++;
        }

        return index;
    }

    /**
     * Adds a counter, or returns the one of the same name.
     *
     * @param name the name of the counter in the reports
     * @return the counter
     * @throws IllegalStateException if the profile has {@value #MAXIMUM_COUNTERS} counters
     */
    public @NotNull ProfileCounter addCounter(@NotNull String name) {
        for (ProfileCounter counter : this.counters) {
            if (counter.getName().equals(name)) {
                return counter;
            }
        }

        if (this.counters.size() == MAXIMUM_COUNTERS) {
            throw Exceptions.newIllegalStateException("A profile holds at most {0} counters: {1}", MAXIMUM_COUNTERS, name);
        }

        ProfileCounter counter = new ProfileCounter(this, name, this.counters.size());

        this.counters.add(counter);

        return counter;
    }

    /**
     * Adds a source, sampled at the end of every frame and described at every report.
     *
     * @param source the source
     */
    public void addSource(@NotNull ProfileSource source) {
        this.sources.add(source);
    }

    /**
     * Removes a source.
     *
     * @param source the source
     * @return {@code true} if the profile held the source, {@code false} otherwise
     */
    public boolean removeSource(@NotNull ProfileSource source) {
        return this.sources.remove(source);
    }

    /**
     * Begins a frame unless one is open: an open frame, such as one whose pass presented nothing, goes on with the next pass.
     */
    public void beginFrame() {
        if (this.frameOpen) {
            return;
        }

        this.owner      = Thread.currentThread();
        this.frameOpen  = true;
        this.frameStart = this.clock.getAsLong();
        this.depth      = 0;

        Arrays.fill(this.frameInclusive, 0, this.sectionCount, 0L);
        Arrays.fill(this.frameSelf, 0, this.sectionCount, 0L);
        Arrays.fill(this.frameCounts, 0, this.counters.size(), 0L);
    }

    /**
     * Ends the open frame: samples the sources, updates the moving averages and, while a session runs, folds the frame into the report interval
     * and the session and makes the interval's report once the interval is over. Does nothing without an open frame.
     */
    public void endFrame() {
        if (!this.frameOpen) {
            return;
        }

        long now = this.clock.getAsLong();
        long total = now - this.frameStart;

        for (int index = 0; index < this.sources.size(); index++) {
            this.sources.get(index).sample(this);
        }

        for (int index = 0; index < this.sectionCount; index++) {
            this.frameSelf[index] = Math.max(0L, this.frameSelf[index]);
            this.recentNanoseconds[index] += (this.frameInclusive[index] - this.recentNanoseconds[index]) / RECENT_WEIGHT;
        }

        this.recentFrameNanoseconds += (total - this.recentFrameNanoseconds) / RECENT_WEIGHT;
        this.frameOpen = false;
        this.depth     = 0;

        if (!this.sessionRunning) {
            return;
        }

        ProfileSection idle = this.idleSection;
        long work = idle == null ? total : total - this.frameInclusive[idle.getIndex()];
        long budget = this.getEffectiveBudget();
        boolean overBudget = budget > 0 && work > budget;
        int counterCount = this.counters.size();

        this.window.addFrame(this.frameInclusive, this.frameSelf, this.sectionCount, total, this.frameCounts, counterCount, overBudget);
        this.sessionWindow.addFrame(this.frameInclusive, this.frameSelf, this.sectionCount, total, this.frameCounts, counterCount, overBudget);

        if (now - this.window.getStartNanoseconds() >= this.reportIntervalNanoseconds) {
            this.closeWindow(now);
        }
    }

    /**
     * Runs work that answers as one frame: {@link #beginFrame()}, the work, then {@link #endFrame()} also if the work fails, and returns its
     * answer. Allocates nothing itself; a caller that runs it in a loop passes work it created once.
     *
     * @param work the work of the frame
     * @return what the work returned
     */
    public boolean runFrame(@NotNull BooleanSupplier work) {
        this.beginFrame();

        try {
            return work.getAsBoolean();
        } finally {
            this.endFrame();
        }
    }

    /**
     * Drops the open frame without counting it, such as a pass that only waited for window events.
     */
    public void cancelFrame() {
        this.frameOpen = false;
        this.depth     = 0;
    }

    /**
     * Starts a session: the report interval and the session start now, and reports are made until {@link #endSession()}. A running session
     * ends first.
     */
    public void startSession() {
        if (this.sessionRunning) {
            this.endSession();
        }

        long now = this.clock.getAsLong();

        this.readGarbageCollections();
        this.window.reset(now, this.garbageCollections, this.garbageCollectionMilliseconds);
        this.sessionWindow.reset(now, this.garbageCollections, this.garbageCollectionMilliseconds);

        this.sessionRunning = true;
    }

    /**
     * Ends the running session: makes and logs the report of the whole session with the sources' session descriptions
     * ({@link ProfileSource#describeSession()}), which becomes the last report. The open report interval is dropped.
     *
     * @return the report of the session, or {@code null} if no session runs
     */
    public @Nullable ProfileReport endSession() {
        if (!this.sessionRunning) {
            return null;
        }

        long now = this.clock.getAsLong();
        List<ProfileNote> notes = this.collectNotes(ProfileSource::describeSession);

        this.readGarbageCollections();

        ProfileReport report = this.sessionWindow.createReport(this, true, now, this.getEffectiveBudget(),
                                                               this.garbageCollections, this.garbageCollectionMilliseconds, notes);

        this.sessionRunning = false;
        this.lastReport     = report;

        LOGGER.info("SESSION PROFILE: {0}", report.format());

        return report;
    }

    /**
     * Begins a measured stretch of a section on the stack of open sections.
     *
     * @param section a section of this profile
     * @throws IllegalStateException if {@value #MAXIMUM_SECTIONS} measured stretches are open
     */
    void beginSection(@NotNull ProfileSection section) {
        assert Thread.currentThread() == this.owner : "A profile is used from the thread that begins its frames.";

        if (this.depth == MAXIMUM_SECTIONS) {
            throw Exceptions.newIllegalStateException("Too many open sections at {0}.", section);
        }

        this.stackSections[this.depth] = section.getIndex();
        this.stackStarts[this.depth]   = this.clock.getAsLong();
        this.stackChildren[this.depth] = 0L;
        this.depth++;
    }

    /**
     * Ends the measured stretch of an open section: adds its time to the section and leaves it out of the enclosing section's self time. The
     * sections opened inside it and left open end with it.
     *
     * @param section a section of this profile
     * @throws IllegalStateException if the section is not open
     */
    void endSection(@NotNull ProfileSection section) {
        long now = this.clock.getAsLong();
        int position = this.depth - 1;

        while (position >= 0 && this.stackSections[position] != section.getIndex()) {
            position--;
        }

        if (position < 0) {
            throw Exceptions.newIllegalStateException("The section {0} is not open.", section);
        }

        while (this.depth > position) {
            this.depth--;

            long elapsed = now - this.stackStarts[this.depth];
            int index = this.stackSections[this.depth];

            this.frameInclusive[index] += elapsed;
            this.frameSelf[index] += elapsed - this.stackChildren[this.depth];

            if (this.depth > 0) {
                this.stackChildren[this.depth - 1] += elapsed;
            }
        }
    }

    /**
     * Adds time measured elsewhere to a section and leaves it out of the parent's self time.
     *
     * @param section     a section of this profile
     * @param nanoseconds the time in nanoseconds, a negative time counts as none
     */
    void addTime(@NotNull ProfileSection section, long nanoseconds) {
        if (nanoseconds <= 0) {
            return;
        }

        ProfileSection parent = section.getParent();

        this.frameInclusive[section.getIndex()] += nanoseconds;
        this.frameSelf[section.getIndex()] +=      nanoseconds;

        if (parent != null) {
            this.frameSelf[parent.getIndex()] -= nanoseconds;
        }
    }

    /**
     * Adds an amount to a counter's count of the frame.
     *
     * @param counter a counter of this profile
     * @param amount  the amount, a negative amount counts as none
     */
    void addCount(@NotNull ProfileCounter counter, long amount) {
        if (amount > 0) {
            this.frameCounts[counter.getIndex()] += amount;
        }
    }

    /**
     * Makes the report of the report interval, logs it if the interval had frames and starts the next interval.
     */
    private void closeWindow(long now) {
        List<ProfileNote> notes = this.collectNotes(ProfileSource::describe);

        this.readGarbageCollections();

        if (this.window.getFrames() > 0) {
            ProfileReport report = this.window.createReport(this, false, now, this.getEffectiveBudget(),
                                                            this.garbageCollections, this.garbageCollectionMilliseconds, notes);

            this.lastReport = report;

            LOGGER.info("PROFILE: {0}", report.format());
        }

        this.window.reset(now, this.garbageCollections, this.garbageCollectionMilliseconds);
    }

    /**
     * Returns the notes of the sources that describe something, in the order the sources were added.
     */
    private @NotNull List<@NotNull ProfileNote> collectNotes(@NotNull Function<@NotNull ProfileSource, @Nullable String> description) {
        List<ProfileNote> notes = new ArrayList<>();

        for (ProfileSource source : this.sources) {
            String note = description.apply(source);

            if (note != null) {
                notes.add(new ProfileNote(source.getName(), note));
            }
        }

        return notes;
    }

    private long getEffectiveBudget() {
        return this.budgetNanoseconds > 0 ? this.budgetNanoseconds : this.tickBudgetNanoseconds;
    }

    private void readGarbageCollections() {
        long count = 0L;
        long milliseconds = 0L;

        for (GarbageCollectorMXBean collector : this.collectors) {
            count += Math.max(0L, collector.getCollectionCount());
            milliseconds += Math.max(0L, collector.getCollectionTime());
        }

        this.garbageCollections            = count;
        this.garbageCollectionMilliseconds = milliseconds;
    }
}
