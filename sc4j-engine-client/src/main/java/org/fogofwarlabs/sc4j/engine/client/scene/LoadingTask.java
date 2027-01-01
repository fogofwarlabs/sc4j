package org.fogofwarlabs.sc4j.engine.client.scene;

import org.jetbrains.annotations.NotNull;

/**
 * Defines a piece of loading work that {@link LoadingService} advances on the render thread in time slices.
 */
public interface LoadingTask {
    /**
     * @return the text shown on the loading screen
     */
    @NotNull String getTitle();

    /**
     * @return {@code true} if the task is complete or cancelled, {@code false} otherwise
     */
    boolean isFinished();

    /**
     * Does up to about {@code budgetNanos} of work on the render thread with the graphics context current.
     *
     * @param budgetNanos the time budget in nanoseconds
     * @return the progress from {@code 0} to {@code 1}
     */
    float advance(long budgetNanos);

    /**
     * Stops the task and frees its partial work; afterwards {@link #isFinished()} returns {@code true}.
     */
    void cancel();
}
