package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.simulation.StatePart;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the targeted action waiting for the player to point at its target. The {@link StandardCommandIssuer} starts it for a targeted action and
 * issues it at the next target; a user interface with its own targeting rules may start an action here as well.
 */
public final class TargetingMode implements StatePart {
    private @Nullable CommandAction action;

    /**
     * Creates a {@link TargetingMode} instance with no action waiting.
     */
    public TargetingMode() {
        this.action = null;
    }

    /**
     * @return the targeted action waiting for its target, or {@code null} if none
     */
    public @Nullable CommandAction findAction() {
        return this.action;
    }

    /**
     * @return {@code true} if an action waits for its target, {@code false} otherwise
     */
    public boolean isActive() {
        return this.action != null;
    }


    /**
     * Lets an action wait for its target, in place of the one waiting.
     *
     * @param action the targeted action
     */
    public void start(@NotNull CommandAction action) {
        this.action = action;
    }

    /**
     * Drops the waiting action.
     *
     * @return {@code true} if an action was waiting, {@code false} otherwise
     */
    public boolean cancel() {
        boolean active = this.action != null;

        this.action = null;

        return active;
    }

    /**
     * Saves the current values, between two ticks.
     * <p>
     * Saves the waiting action.
     *
     * @return the saved values
     */
    @Override
    public StatePart.@NotNull SavedValues saveValues() {
        CommandAction waiting = this.action;

        return () -> this.action = waiting;
    }
}
