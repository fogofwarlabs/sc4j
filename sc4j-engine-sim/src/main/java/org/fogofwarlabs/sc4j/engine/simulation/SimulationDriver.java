package org.fogofwarlabs.sc4j.engine.simulation;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.ComputeLane;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides when the ticks of a {@link Simulation} run. The caller requests each tick with {@link #runTick()} at its own pace.
 * <p>
 * A driver runs one game: two game sessions with the same driver play the same game. The simulation of the game can change, for example when
 * a replay restarts, so {@link #getSimulation()} is not constant.
 */
public interface SimulationDriver {
    /**
     * @return the current simulation of the game
     */
    @NotNull Simulation getSimulation();

    /**
     * Returns the number of ticks the game ran. It does not change while the driver goes back and runs earlier ticks again.
     *
     * @return the number of ticks
     * @implSpec Returns the number of ticks of the simulation ({@link Simulation#getTick()}).
     */
    default int getPresentTick() {
        return this.getSimulation().getTick();
    }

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
     * Saves the current state of the game and of everything the driver keeps beside it, between two ticks. The game goes back to it with
     * {@link SimulationState#restore()}.
     *
     * @return the created {@link SimulationState} instance
     * @throws IllegalStateException if the driver cannot save a state, the game cannot snapshot, or a tick failed
     * @implSpec Throws an {@link IllegalStateException}.
     */
    default @NotNull SimulationState saveState() {
        throw Exceptions.newIllegalStateException("The driver of the game cannot save a state.");
    }

    /**
     * Runs the next tick of the simulation if it may run now.
     *
     * @return {@code true} if a new tick ran, {@code false} otherwise
     */
    boolean runTick();
}
