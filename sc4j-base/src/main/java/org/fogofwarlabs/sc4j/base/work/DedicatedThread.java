package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.log.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;

/**
 * Runs dedicated work of a scope on a platform daemon thread of its own. The state bound by the thread's spec is attached before the work and
 * detached after it.
 */
abstract class DedicatedThread extends ServiceThread {
    private static final @NotNull Logger LOGGER = Logger.of(DedicatedThread.class);

    private final @Nullable ThreadBinding binding;
    private final @NotNull Thread thread;

    /**
     * Creates a {@link DedicatedThread} instance with its unstarted thread.
     *
     * @param scope the scope of the thread
     * @param spec  the spec of the thread
     */
    DedicatedThread(@NotNull WorkScope scope, @NotNull ThreadSpec spec) {
        super(scope);

        this.binding = spec.findBinding();
        this.thread  = scope.getService().createThread(spec, this::run);
    }

    /**
     * @return the thread's name, with its number for a numbered spec
     */
    @Override
    public @NotNull String getName() {
        return this.thread.getName();
    }

    /**
     * @return {@code true} if the work has not ended, {@code false} otherwise
     */
    @Override
    public boolean isAlive() {
        return this.thread.isAlive();
    }

    /**
     * @return {@code true} if the calling thread is this thread, {@code false} otherwise
     */
    @Override
    public boolean isCurrent() {
        return Thread.currentThread() == this.thread;
    }


    /**
     * Waits until the work ended.
     *
     * @throws InterruptedException if the wait is interrupted
     */
    @Override
    public void join() throws InterruptedException {
        this.thread.join();
    }

    /**
     * Waits until the work ended, at most a time.
     *
     * @param timeout the longest wait
     * @return {@code true} if the work ended, {@code false} if the wait ran out
     * @throws InterruptedException if the wait is interrupted
     */
    @Override
    public boolean join(@NotNull Duration timeout) throws InterruptedException {
        return this.thread.join(timeout);
    }

    /**
     * Stops the work: requests the stop, interrupts the thread and waits for it up to the scope's stop timeout, keeping the caller's interrupt
     * flag. A thread still running after the wait is logged. Called on the thread itself, it only requests the stop.
     */
    @Override
    public void stop() {
        this.requestStop();

        if (this.isCurrent()) {
            return;
        }

        this.thread.interrupt();

        Duration timeout = this.getScope().getService().getSettings().getStopTimeout();
        boolean interrupted = false;
        boolean joined = false;

        try {
            joined = this.thread.join(timeout);
        } catch (InterruptedException exception) {
            interrupted = true;
        }

        if (!joined) {
            LOGGER.warning("WORK: thread {0} still running after {1} ms", this.getName(), timeout.toMillis());
        }

        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }


    /**
     * Starts the work.
     */
    @Override
    void start() {
        this.thread.start();
    }

    /**
     * Interrupts the thread of the work.
     */
    @Override
    void interrupt() {
        this.thread.interrupt();
    }

    /**
     * Runs the work on the thread, between the attach and the detach of the bound state.
     */
    abstract void runWork();

    private void run() {
        try {
            if (this.binding != null) {
                this.binding.attach();
            }

            try {
                this.runWork();
            } finally {
                if (this.binding != null) {
                    this.binding.detach();
                }
            }
        } finally {
            this.end();
        }
    }
}
