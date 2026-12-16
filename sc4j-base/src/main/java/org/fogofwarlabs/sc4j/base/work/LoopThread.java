package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;

import java.time.Duration;

/**
 * Runs a loop on a dedicated platform daemon thread of a scope ({@link WorkScope#startLoop}): a step, then a sleep of the period, until the
 * stop is requested, a step is interrupted or the sleep is interrupted.
 */
final class LoopThread extends DedicatedThread {
    private final @NotNull Duration period;
    private final @NotNull ServiceLoop loop;

    /**
     * Creates a {@link LoopThread} instance with its unstarted thread.
     *
     * @param scope  the scope of the loop
     * @param spec   the spec of the loop's thread
     * @param period the sleep after each step
     * @param loop   the step of the loop
     */
    LoopThread(@NotNull WorkScope scope, @NotNull ThreadSpec spec, @NotNull Duration period, @NotNull ServiceLoop loop) {
        super(scope, spec);

        this.period = period;
        this.loop   = loop;
    }

    /**
     * Runs the work on the thread, between the attach and the detach of the bound state.
     */
    @Override
    void runWork() {
        while (!this.isStopRequested() && this.runStep(this.loop) && !this.isStopRequested()) {
            try {
                Thread.sleep(this.period);
            } catch (InterruptedException exception) {
                return;
            }
        }
    }
}
