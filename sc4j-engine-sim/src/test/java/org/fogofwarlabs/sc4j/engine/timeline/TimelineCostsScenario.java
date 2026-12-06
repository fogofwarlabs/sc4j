package org.fogofwarlabs.sc4j.engine.timeline;

import org.jetbrains.annotations.NotNull;

/**
 * Creates the {@link TimelineCosts} of a timeline that measured given times, for the tests of what chooses by the costs.
 */
public final class TimelineCostsScenario {
    /**
     * Creates a {@link TimelineCosts} instance that measured the given times once.
     *
     * @param snapshotInterval the ticks between two snapshots of the timeline
     * @param captureNanos     the time of a snapshot capture in nanoseconds
     * @param restoreNanos     the time of a snapshot restore in nanoseconds
     * @param simulationNanos  the simulation time of one tick in nanoseconds
     * @return the created {@link TimelineCosts} instance
     */
    public static @NotNull TimelineCosts createCosts(int snapshotInterval, long captureNanos, long restoreNanos, long simulationNanos) {
        TimelineCosts costs = new TimelineCosts(snapshotInterval);

        costs.addCapture(captureNanos);
        costs.addRestore(restoreNanos);
        costs.addSimulation(simulationNanos);

        return costs;
    }

    private TimelineCostsScenario() {
    }
}
