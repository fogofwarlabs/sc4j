package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;

/**
 * Follows a run that a tool started ({@link RuntimeStarter}).
 */
@OpenToMods("Only the run it was started for.")
public interface StartedRuntime {
    /**
     * Waits for the end of the run.
     *
     * @return the exit status of the run
     * @throws InterruptedException if the wait is interrupted
     */
    int waitFor() throws InterruptedException;

    /**
     * Waits for the end of the run for a limited time.
     *
     * @param timeout the longest wait
     * @return {@code true} if the run ended, {@code false} otherwise
     * @throws InterruptedException if the wait is interrupted
     */
    boolean waitFor(@NotNull Duration timeout) throws InterruptedException;

    /**
     * Stops the run.
     */
    void stop();
}
