package org.fogofwarlabs.sc4j.engine.timeline;

import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.jetbrains.annotations.NotNull;

/**
 * Creates {@link TimelineCosts} and adds measured times, captures and part costs to them, for the tests of timeline costs.
 */
public final class TimelineCostsScenario {
    /**
     * Creates a {@link TimelineCosts} instance of a timeline that measured the given times once.
     *
     * @param timeline        the measured timeline
     * @param captureNanos    the time of a snapshot capture in nanoseconds
     * @param restoreNanos    the time of a snapshot restore in nanoseconds
     * @param simulationNanos the simulation time of one tick in nanoseconds
     * @return the created {@link TimelineCosts} instance
     */
    public static @NotNull TimelineCosts createCosts(@NotNull Timeline timeline, long captureNanos, long restoreNanos, long simulationNanos) {
        TimelineCosts costs = new TimelineCosts(timeline);

        addMeasurements(costs, captureNanos, simulationNanos, 1);
        addRestores(costs, restoreNanos, 1);

        return costs;
    }

    /**
     * Adds measured capture and simulation times to costs, each a number of times.
     *
     * @param costs           the costs
     * @param captureNanos    the time of a snapshot capture in nanoseconds
     * @param simulationNanos the simulation time of one tick in nanoseconds
     * @param count           the number of measurements of each time
     */
    public static void addMeasurements(@NotNull TimelineCosts costs, long captureNanos, long simulationNanos, int count) {
        for (int index = 0; index < count; index++) {
            costs.addCapture(captureNanos, 0L);
            costs.addSimulation(simulationNanos);
        }
    }

    /**
     * Counts captures of kept snapshots before runs of new ticks in costs.
     *
     * @param costs the costs
     * @param count the number of captures
     */
    public static void addNewTickCaptures(@NotNull TimelineCosts costs, int count) {
        for (int index = 0; index < count; index++) {
            costs.addNewTickCapture();
        }
    }

    /**
     * Adds measured restore times to costs.
     *
     * @param costs        the costs
     * @param restoreNanos the time of a snapshot restore in nanoseconds
     * @param count        the number of restores
     */
    public static void addRestores(@NotNull TimelineCosts costs, long restoreNanos, int count) {
        for (int index = 0; index < count; index++) {
            costs.addRestore(restoreNanos);
        }
    }

    /**
     * Adds measured simulation times of re-simulated ticks to costs.
     *
     * @param costs           the costs
     * @param simulationNanos the simulation time of one tick in nanoseconds
     * @param count           the number of re-simulated ticks
     */
    public static void addResimulations(@NotNull TimelineCosts costs, long simulationNanos, int count) {
        for (int index = 0; index < count; index++) {
            costs.addResimulation(simulationNanos);
        }
    }

    /**
     * Adds the measured capture of the first part of the captures to costs.
     *
     * @param costs  the costs
     * @param part   the part
     * @param nanos  the time of the part's capture in nanoseconds
     * @param copied {@code true} if the part was copied from an earlier capture, {@code false} if it wrote its values
     */
    public static void addPart(@NotNull TimelineCosts costs, @NotNull SnapshotContributor part, long nanos, boolean copied) {
        costs.addPart(0, part, 0, nanos, copied);
    }

    private TimelineCostsScenario() {
    }
}
