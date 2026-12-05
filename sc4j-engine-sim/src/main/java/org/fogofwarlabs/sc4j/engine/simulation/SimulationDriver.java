package org.fogofwarlabs.sc4j.engine.simulation;

import org.jetbrains.annotations.NotNull;

/**
 * Decides when the ticks of a {@link Simulation} run: local play runs a tick whenever asked, a network session once the participants' inputs
 * let it, a replay player along its playback position. A client or a headless run asks its driver for each tick at its own pace.
 */
public interface SimulationDriver {
    /**
     * @return the simulation the driver runs
     */
    @NotNull Simulation getSimulation();


    /**
     * Runs the next tick of the simulation if it may run now.
     *
     * @return {@code true} if a new tick ran, {@code false} otherwise (the driver waits, for example for a participant)
     */
    boolean runTick();
}
