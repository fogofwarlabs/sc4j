package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.base.work.ComputeLane;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides when the ticks of a {@link Simulation} run. The caller asks the driver for each tick at its own pace.
 */
public interface SimulationDriver {
    /**
     * @return the simulation the driver runs
     */
    @NotNull Simulation getSimulation();

    /**
     * Sets the compute lane of the driver's data-parallel work, such as the captures of its timeline. The game session that holds the driver
     * sets the lane of its work scope and clears it when it closes.
     *
     * @param compute the compute lane, or {@code null} to run that work on the calling thread
     * @implSpec Ignores the lane.
     */
    default void setCompute(@Nullable ComputeLane compute) {
    }


    /**
     * Runs the next tick of the simulation if it may run now.
     *
     * @return {@code true} if a new tick ran, {@code false} otherwise
     */
    boolean runTick();
}
