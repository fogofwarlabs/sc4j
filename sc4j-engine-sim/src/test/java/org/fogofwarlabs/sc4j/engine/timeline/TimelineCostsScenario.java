package org.fogofwarlabs.sc4j.engine.timeline;

import org.jetbrains.annotations.NotNull;

/**
 * Creates the {@link TimelineCosts} of a timeline that measured given times, for the tests of what chooses by the costs.
 */
public final class TimelineCostsScenario {
    /**
     * Creates a {@link TimelineCosts} instance of a timeline that measured the given times once.
     *
     * @param timeline        the timeline, whose snapshot interval the costs name
     * @param captureNanos    the time of a snapshot capture in nanoseconds
     * @param restoreNanos    the time of a snapshot restore in nanoseconds
     * @param simulationNanos the simulation time of one tick in nanoseconds
     * @return the created {@link TimelineCosts} instance
     */
    public static @NotNull TimelineCosts createCosts(@NotNull Timeline timeline, long captureNanos, long restoreNanos, long simulationNanos) {
        TimelineCosts costs = new TimelineCosts(timeline);

        costs.addCapture(captureNanos, 0L);
        costs.addRestore(restoreNanos);
        costs.addSimulation(simulationNanos);

        return costs;
    }

    private TimelineCostsScenario() {
    }
}
