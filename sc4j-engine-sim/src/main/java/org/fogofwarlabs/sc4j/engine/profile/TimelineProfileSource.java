package org.fogofwarlabs.sc4j.engine.profile;

import org.fogofwarlabs.sc4j.engine.timeline.SnapshotPartCost;
import org.fogofwarlabs.sc4j.engine.timeline.TimelineCosts;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Feeds the costs of a timeline ({@link TimelineCosts}) into a {@link Profile}: at the end of each frame it adds the time of the snapshot
 * captures, of the snapshot restores and of the re-simulation of ticks since the last frame to the {@value #CAPTURE_SECTION},
 * {@value #RESTORE_SECTION} and {@value #RESIMULATION_SECTION} sections within the ticks section, and the restores and the re-simulated ticks
 * to the {@value #ROLLBACKS_COUNTER} and {@value #RESIMULATED_TICKS_COUNTER} counters. The report of a session describes the average costs and the
 * {@value #DESCRIBED_PARTS} parts of the simulation state whose captures take longest; a cost never measured is left out.
 */
public final class TimelineProfileSource implements ProfileSource {
    /**
     * The name of the source in the reports.
     */
    public static final @NotNull String NAME = "timeline";
    /**
     * The name of the section of the snapshot captures.
     */
    public static final @NotNull String CAPTURE_SECTION = "capture";
    /**
     * The name of the section of the snapshot restores.
     */
    public static final @NotNull String RESTORE_SECTION = "restore";
    /**
     * The name of the section of the re-simulation of ticks.
     */
    public static final @NotNull String RESIMULATION_SECTION = "resimulation";
    /**
     * The name of the counter of the snapshot restores.
     */
    public static final @NotNull String ROLLBACKS_COUNTER = "rollbacks";
    /**
     * The name of the counter of the re-simulated ticks.
     */
    public static final @NotNull String RESIMULATED_TICKS_COUNTER = "resimulated ticks";
    /**
     * The parts of the simulation state the report of a session describes.
     */
    public static final int DESCRIBED_PARTS = 8;

    private static final long NANOSECONDS_PER_MICROSECOND = 1000L;

    private static void appendCost(@NotNull StringBuilder text, @NotNull String name, long averageNanoseconds, long count) {
        if (averageNanoseconds != TimelineCosts.UNKNOWN && count > 0) {
            text.append(", ").append(name).append(' ').append(averageNanoseconds / NANOSECONDS_PER_MICROSECOND).append(" us x ").append(count);
        }
    }


    private final @NotNull TimelineCosts costs;

    private final @NotNull ProfileSection capture;
    private final @NotNull ProfileSection restore;
    private final @NotNull ProfileSection resimulation;
    private final @NotNull ProfileCounter rollbacks;
    private final @NotNull ProfileCounter resimulatedTicks;

    private long captureNanoseconds;
    private long restoreNanoseconds;
    private long resimulationNanoseconds;
    private long restoreCount;
    private long resimulatedTickCount;

    /**
     * Creates a {@link TimelineProfileSource} instance that adds its sections within a ticks section and its counters to the section's profile.
     * It adds only the costs measured after its creation.
     *
     * @param costs the costs of the timeline
     * @param ticks the section of the ticks that run the timeline, such as {@link PacerProfile#getTicks()}
     * @throws IllegalArgumentException if the profile has a section of the same name within another parent
     * @throws IllegalStateException    if the profile cannot hold more sections or counters
     */
    public TimelineProfileSource(@NotNull TimelineCosts costs, @NotNull ProfileSection ticks) {
        Profile profile = ticks.getProfile();

        this.costs = costs;

        this.capture          = profile.addSection(CAPTURE_SECTION, ticks);
        this.restore          = profile.addSection(RESTORE_SECTION, ticks);
        this.resimulation     = profile.addSection(RESIMULATION_SECTION, ticks);
        this.rollbacks        = profile.addCounter(ROLLBACKS_COUNTER);
        this.resimulatedTicks = profile.addCounter(RESIMULATED_TICKS_COUNTER);

        this.captureNanoseconds      = costs.getCaptureTotalNanos();
        this.restoreNanoseconds      = costs.getRestoreTotalNanos();
        this.resimulationNanoseconds = costs.getResimulationTotalNanos();
        this.restoreCount            = costs.getRestoreCount();
        this.resimulatedTickCount    = costs.getResimulatedTicks();
    }

    /**
     * @return the name of the source in the reports, {@value #NAME}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }


    /**
     * Adds what changed since the last frame to the profile's sections and counters: the capture, restore and re-simulation times and counts.
     *
     * @param profile the profile whose frame ends
     */
    @Override
    public void sample(@NotNull Profile profile) {
        long capturedNanoseconds = this.costs.getCaptureTotalNanos();
        long restoredNanoseconds = this.costs.getRestoreTotalNanos();
        long resimulatedNanoseconds = this.costs.getResimulationTotalNanos();
        long restoredCount = this.costs.getRestoreCount();
        long resimulatedCount = this.costs.getResimulatedTicks();

        this.capture.add(capturedNanoseconds - this.captureNanoseconds);
        this.restore.add(restoredNanoseconds - this.restoreNanoseconds);
        this.resimulation.add(resimulatedNanoseconds - this.resimulationNanoseconds);
        this.rollbacks.add(restoredCount - this.restoreCount);
        this.resimulatedTicks.add(resimulatedCount - this.resimulatedTickCount);

        this.captureNanoseconds      = capturedNanoseconds;
        this.restoreNanoseconds      = restoredNanoseconds;
        this.resimulationNanoseconds = resimulatedNanoseconds;
        this.restoreCount            = restoredCount;
        this.resimulatedTickCount    = resimulatedCount;
    }

    /**
     * Describes the source's state for the report of a whole session: the timeline's snapshot interval, the average capture, restore and
     * simulation times with their counts and the parts whose captures take longest; costs never measured are left out.
     *
     * @return the description
     */
    @Override
    public @NotNull String describeSession() {
        StringBuilder text = new StringBuilder("snapshot every " + this.costs.getSnapshotInterval() + " ticks");

        appendCost(text, "capture", this.costs.getCaptureNanos(), this.costs.getCaptureCount());
        appendCost(text, "restore", this.costs.getRestoreNanos(), this.costs.getRestoreCount());
        appendCost(text, "simulation", this.costs.getSimulationNanos(), this.costs.getSimulationCount());

        List<SnapshotPartCost> sorted = new ArrayList<>(this.costs.getPartCosts());
        List<String> parts = new ArrayList<>();

        sorted.sort(Comparator.comparingLong(SnapshotPartCost::getCaptureNanos).reversed());

        for (int index = 0; index < Math.min(sorted.size(), DESCRIBED_PARTS); index++) {
            SnapshotPartCost part = sorted.get(index);

            if (part.getCaptureNanos() != TimelineCosts.UNKNOWN) {
                parts.add(part.getName() + " " + part.getCaptureNanos() / NANOSECONDS_PER_MICROSECOND + " us");
            }
        }

        if (!parts.isEmpty()) {
            text.append(", parts ").append(String.join(", ", parts));
        }

        return text.toString();
    }
}
