package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.client.scene.LoadingTask;
import org.fogofwarlabs.sc4j.engine.client.scene.Scene;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Runs the steps of a scene's preparation ({@link Scene#prepare}) in order, one step per advance, and keeps the failure of a step for the
 * scene's open, which throws it ({@link #throwFailure()}). A step that fails ends the task; the steps after it do not run.
 */
final class SceneLoadingTask implements LoadingTask {
    /**
     * Does a step of a scene's preparation.
     */
    @FunctionalInterface
    interface Step {
        /**
         * Runs the step once.
         *
         * @return {@code true} if the step is complete, {@code false} to run it again at the next advance
         * @throws IOException if what the step loads cannot be read
         */
        boolean run() throws IOException;
    }

    private final @NotNull String title;
    private final @NotNull List<@NotNull Step> steps;

    private int completedSteps;
    private @Nullable Exception failure;
    private boolean cancelled;

    /**
     * Creates a {@link SceneLoadingTask} instance.
     *
     * @param title the text shown on the loading screen
     * @param steps the steps, in the order they run
     */
    SceneLoadingTask(@NotNull String title, @NotNull Step @NotNull ... steps) {
        this.title = title;
        this.steps = List.of(steps);

        this.completedSteps = 0;
        this.failure        = null;
        this.cancelled      = false;
    }

    /**
     * @return the text shown on the loading screen
     */
    @Override
    public @NotNull String getTitle() {
        return this.title;
    }

    /**
     * @return {@code true} if the task is complete or cancelled, {@code false} otherwise
     */
    @Override
    public boolean isFinished() {
        return this.cancelled || this.failure != null || this.completedSteps == this.steps.size();
    }


    /**
     * Does up to about {@code budgetNanoseconds} of work on the render thread with the graphics context current.
     * <p>
     * Runs the next step once; a step that throws ends the task with its failure.
     *
     * @param budgetNanoseconds the time budget in nanoseconds
     * @return the progress from {@code 0} to {@code 1}
     */
    @Override
    public float advance(long budgetNanoseconds) {
        if (this.isFinished()) {
            return 1;
        }

        try {
            if (this.steps.get(this.completedSteps).run()) {
                this.completedSteps++;
            }
        } catch (IOException | RuntimeException exception) {
            this.failure = exception;

            return 1;
        }

        return (float) this.completedSteps / this.steps.size();
    }

    /**
     * Throws the failure of the step that ended the task, if any.
     *
     * @throws IOException if a step failed to read what it loads
     */
    void throwFailure() throws IOException {
        Exception current = this.failure;

        if (current instanceof IOException exception) {
            throw exception;
        }

        if (current instanceof RuntimeException exception) {
            throw exception;
        }
    }

    /**
     * Stops the task and frees its partial work; afterwards {@link #isFinished()} returns {@code true}.
     * <p>
     * The steps after the running one do not run; what the completed steps loaded stays with the scene, which releases it when it closes.
     */
    @Override
    public void cancel() {
        this.cancelled = true;
    }
}
