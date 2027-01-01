package org.fogofwarlabs.sc4j.engine.simulation;

import org.jetbrains.annotations.NotNull;

/**
 * Saves the values beside a game that a {@link SimulationState} includes, such as the commands that wait for the next tick or the camera of the
 * screen. A simulation holds its parts ({@link Simulation#addStatePart}).
 */
@FunctionalInterface
public interface StatePart {
    /**
     * Holds the values of a {@link StatePart} that a {@link SimulationState} saved. It can restore them any number of times.
     */
    @FunctionalInterface
    interface SavedValues {
        /**
         * Checks whether the values can be restored. Called before the game and the parts are changed.
         *
         * @throws IllegalStateException if the values cannot be restored
         * @implSpec Does nothing.
         */
        default void checkRestore() {
        }

        /**
         * Restores the values. Called after the game was restored and before the listeners are called ({@link TickListener#onRestore}).
         */
        void restore();
    }

    /**
     * Saves the current values, between two ticks.
     *
     * @return the saved values
     */
    @NotNull SavedValues saveValues();
}
