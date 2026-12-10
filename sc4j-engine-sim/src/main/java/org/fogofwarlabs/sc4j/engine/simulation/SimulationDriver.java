package org.fogofwarlabs.sc4j.engine.simulation;

import org.jetbrains.annotations.NotNull;

/**
 * Decides when the ticks of a {@link Simulation} run. The caller asks the driver for each tick at its own pace.
 */
public interface SimulationDriver {
    /**
     * @return the simulation the driver runs
     */
    @NotNull Simulation getSimulation();


    /**
     * Runs the next tick of the simulation if it may run now.
     *
     * @return {@code true} if a new tick ran, {@code false} otherwise
     */
    boolean runTick();
}
