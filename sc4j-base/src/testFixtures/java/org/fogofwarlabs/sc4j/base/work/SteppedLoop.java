package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;

import java.time.Duration;

/**
 * Runs a loop of the direct service without a thread: one step each time the test steps the loops ({@link DirectWorkService#stepLoops()}),
 * until the stop is requested or a step is interrupted.
 */
final class SteppedLoop extends ServiceThread {
    private final @NotNull DirectWorkService service;
    private final @NotNull String name;
    private final @NotNull ServiceLoop loop;

    private volatile boolean ended;

    /**
     * Creates a {@link SteppedLoop} instance.
     *
     * @param scope   the scope of the loop
     * @param service the direct service that steps the loop
     * @param name    the name of the loop
     * @param loop    the step of the loop
     */
    SteppedLoop(@NotNull WorkScope scope, @NotNull DirectWorkService service, @NotNull String name, @NotNull ServiceLoop loop) {
        super(scope);

        this.service = service;
        this.name    = name;
        this.loop    = loop;

        this.ended = false;
    }

    /**
     * @return the thread's name, with its number for a numbered spec
     */
    @Override
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return {@code true} if the work has not ended, {@code false} otherwise
     */
    @Override
    public boolean isAlive() {
        return !this.ended;
    }

    /**
     * @return {@code true} if the calling thread is this thread, {@code false} otherwise
     */
    @Override
    public boolean isCurrent() {
        return false;
    }


    /**
     * Waits until the work ended. A loop without a thread has nothing to wait for.
     */
    @Override
    public void join() {
    }

    /**
     * Waits until the work ended, at most a time. A loop without a thread has nothing to wait for.
     *
     * @param timeout the longest wait
     * @return {@code true}
     */
    @Override
    public boolean join(@NotNull Duration timeout) {
        return true;
    }

    /**
     * Stops the work: requests the stop and ends the loop.
     */
    @Override
    public void stop() {
        this.requestStop();
        this.end();
    }


    /**
     * Starts the work: lists the loop for the test's steps.
     */
    @Override
    void start() {
        this.service.addLoop(this);
    }

    /**
     * Interrupts the thread of the work. A loop without a thread has nothing to interrupt.
     */
    @Override
    void interrupt() {
    }

    /**
     * Runs one step on the calling thread, unless the loop ended; a requested stop or an interrupted step ends the loop.
     */
    void step() {
        if (this.ended) {
            return;
        }

        if (this.isStopRequested() || !this.runStep(this.loop)) {
            this.end();
        }
    }

    /**
     * Removes the ended work from its scope.
     */
    @Override
    void end() {
        this.ended = true;

        super.end();
    }
}
