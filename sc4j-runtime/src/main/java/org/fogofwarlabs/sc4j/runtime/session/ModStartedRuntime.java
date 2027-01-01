package org.fogofwarlabs.sc4j.runtime.session;

import org.fogofwarlabs.sc4j.engine.mod.StartedRuntime;
import org.fogofwarlabs.sc4j.install.runtime.RuntimeProcess;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;

/**
 * Follows the process of a run that a tool started.
 */
final class ModStartedRuntime implements StartedRuntime {
    private final @NotNull RuntimeProcess process;

    /**
     * Creates a {@link ModStartedRuntime} instance.
     *
     * @param process the started process
     */
    ModStartedRuntime(@NotNull RuntimeProcess process) {
        this.process = process;
    }

    /**
     * Waits for the end of the run.
     *
     * @return the exit status of the run
     * @throws InterruptedException if the wait is interrupted
     */
    @Override
    public int waitFor() throws InterruptedException {
        return this.process.waitFor();
    }

    /**
     * Waits for the end of the run for a limited time.
     *
     * @param timeout the longest wait
     * @return {@code true} if the run ended, {@code false} otherwise
     * @throws InterruptedException if the wait is interrupted
     */
    @Override
    public boolean waitFor(@NotNull Duration timeout) throws InterruptedException {
        return this.process.waitFor(timeout);
    }

    /**
     * Stops the run.
     */
    @Override
    public void stop() {
        this.process.stop();
    }
}
