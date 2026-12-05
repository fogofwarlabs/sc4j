package org.fogofwarlabs.sc4j.testmod;

import org.fogofwarlabs.sc4j.engine.mod.HeadlessTask;
import org.fogofwarlabs.sc4j.engine.mod.LaunchRequest;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.ModRun;
import org.jetbrains.annotations.NotNull;

/**
 * A headless task of a test mod, named {@value #NAME}, that runs the mod's code.
 */
public final class TestTask implements HeadlessTask {
    /**
     * The name of every test mod's task.
     */
    public static final @NotNull String NAME = "run";

    /**
     * Runs the code of a test mod's task.
     */
    @FunctionalInterface
    public interface Body {
        /**
         * Runs the task.
         *
         * @param run     the mod's run
         * @param request the launch request
         * @throws ModException if the task fails
         */
        void run(@NotNull ModRun run, @NotNull LaunchRequest request) throws ModException;
    }


    private final @NotNull Body body;

    /**
     * Creates a {@link TestTask} instance.
     *
     * @param body the code of the task
     */
    public TestTask(@NotNull Body body) {
        this.body = body;
    }

    /**
     * @return the name of the task on the command line, {@value #NAME}
     */
    @Override
    public @NotNull String getName() {
        return NAME;
    }

    /**
     * Runs the task until it is done.
     *
     * @param run     the mod's run: context, identity, game definition, games, resources, formats and services
     * @param request what the run is asked to start: a replay to play or a game to join
     * @throws ModException if the task refuses its arguments or the launch request, or fails
     */
    @Override
    public void run(@NotNull ModRun run, @NotNull LaunchRequest request) throws ModException {
        this.body.run(run, request);
    }
}
