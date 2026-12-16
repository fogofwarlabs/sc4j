package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;

import java.time.Duration;

/**
 * Runs dedicated work of a scope: a body that runs once ({@link WorkScope#startThread}) or a loop that runs a step, then sleeps its period,
 * until it is stopped ({@link WorkScope#startLoop}). The work service decides how the work runs; the service of {@link WorkService#create}
 * runs it on a platform daemon thread of its own. The scope's close requests the stop, interrupts the thread and waits for it.
 */
public abstract class ServiceThread {
    private final @NotNull WorkScope scope;

    private volatile boolean stopRequested;

    /**
     * Creates a {@link ServiceThread} instance.
     *
     * @param scope the scope of the work
     */
    ServiceThread(@NotNull WorkScope scope) {
        this.scope = scope;

        this.stopRequested = false;
    }

    /**
     * @return the thread's name, with its number for a numbered spec
     */
    public abstract @NotNull String getName();

    /**
     * @return {@code true} if the work has not ended, {@code false} otherwise
     */
    public abstract boolean isAlive();

    /**
     * @return {@code true} if the calling thread is this thread, {@code false} otherwise
     */
    public abstract boolean isCurrent();

    /**
     * @return {@code true} if the stop was requested, {@code false} otherwise
     */
    public boolean isStopRequested() {
        return this.stopRequested;
    }

    /**
     * @return the scope of the work
     */
    @NotNull WorkScope getScope() {
        return this.scope;
    }


    /**
     * Requests the stop: a loop ends before its next step; a body reads it with {@link #isStopRequested()}.
     */
    public void requestStop() {
        this.stopRequested = true;
    }

    /**
     * Waits until the work ended.
     *
     * @throws InterruptedException if the wait is interrupted
     */
    public abstract void join() throws InterruptedException;

    /**
     * Waits until the work ended, at most a time.
     *
     * @param timeout the longest wait
     * @return {@code true} if the work ended, {@code false} if the wait ran out
     * @throws InterruptedException if the wait is interrupted
     */
    public abstract boolean join(@NotNull Duration timeout) throws InterruptedException;

    /**
     * Stops the work: requests the stop, interrupts the thread and waits for it up to the scope's stop timeout, keeping the caller's interrupt
     * flag. A thread still running after the wait is logged. Called on the thread itself, it only requests the stop.
     */
    public abstract void stop();


    /**
     * Starts the work.
     */
    abstract void start();

    /**
     * Interrupts the thread of the work.
     */
    abstract void interrupt();

    /**
     * Runs one step of a loop.
     *
     * @param loop the loop
     * @return {@code false} if the step was interrupted, which ends the loop, {@code true} otherwise
     */
    boolean runStep(@NotNull ServiceLoop loop) {
        try {
            loop.step();
        } catch (InterruptedException exception) {
            return false;
        } catch (Exception exception) {
            WorkService.logFailure(this.getName() + " step failed", exception);
        }

        return true;
    }

    /**
     * Removes the ended work from its scope.
     */
    void end() {
        this.scope.removeThread(this);
    }
}
