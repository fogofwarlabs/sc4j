package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.*;

/**
 * Runs tasks one at a time, in their order, on one dedicated platform thread of a scope, for state that belongs to one thread or a thread
 * with a special stack ({@link WorkScope#startExecutor}). A call from the executor's own thread runs inline.
 * <p>
 * The close lets the tasks given before it run, ends the thread and waits for it; the scope's close stops its executors and waits for their
 * threads up to its stop timeout.
 */
public final class DedicatedExecutor implements Executor, AutoCloseable {
    /**
     * Ends the executor's thread once the tasks before it ran.
     */
    private static final @NotNull Runnable STOP = () -> {
    };

    /**
     * A task that gives a result or throws.
     *
     * @param <T> the type of the result
     * @param <E> the type of the checked failure
     */
    @FunctionalInterface
    public interface Task<T, E extends Exception> {
        /**
         * Runs the task.
         *
         * @return the result
         * @throws E if the task fails
         */
        T run() throws E;
    }


    private final @NotNull WorkScope scope;

    private final @NotNull BlockingQueue<@NotNull Runnable> queue;
    private final @NotNull ServiceThread thread;
    private boolean closed;

    /**
     * Creates a {@link DedicatedExecutor} instance with its unstarted thread.
     *
     * @param scope the scope of the thread
     * @param spec  the spec of the thread
     */
    DedicatedExecutor(@NotNull WorkScope scope, @NotNull ThreadSpec spec) {
        this.scope = scope;

        this.queue  = new LinkedBlockingQueue<>();
        this.thread = new OneShotThread(scope, spec, this::runTasks);
        this.closed = false;
    }

    /**
     * @return the thread of the executor
     */
    public @NotNull ServiceThread getThread() {
        return this.thread;
    }

    /**
     * @return {@code true} if the calling thread is the executor's thread, {@code false} otherwise
     */
    public boolean isCurrentThread() {
        return this.thread.isCurrent();
    }


    /**
     * Runs a task on the executor's thread and waits for it without being interruptible, keeping the caller's interrupt flag; a call from the
     * executor's own thread runs inline.
     *
     * @param task the task
     * @param <T>  the type of the result
     * @param <E>  the type of the checked failure
     * @return the result of the task
     * @throws E                     if the task throws a checked failure
     * @throws IllegalStateException if the executor is closed
     */
    public <T, E extends Exception> T call(@NotNull Task<T, E> task) throws E {
        if (this.isCurrentThread()) {
            return task.run();
        }

        CompletableFuture<T> result = new CompletableFuture<>();

        this.enqueue(() -> {
            try {
                result.complete(task.run());
            } catch (Throwable throwable) {
                result.completeExceptionally(throwable);
            }
        });

        boolean interrupted = false;

        try {
            while (true) {
                try {
                    return result.get();
                } catch (InterruptedException exception) {
                    interrupted = true;
                }
            }
        } catch (ExecutionException exception) {
            throw WorkService.<E>rethrowUnchecked(exception.getCause());
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Queues a task for the executor's thread without waiting for it; a failure is logged.
     *
     * @param task the task
     * @throws IllegalStateException if the executor is closed
     */
    @Override
    public void execute(@NotNull Runnable task) {
        String name = this.thread.getName();

        this.enqueue(() -> {
            try {
                task.run();
            } catch (Throwable throwable) {
                WorkService.logFailure(name, this.scope, throwable);
            }
        });
    }

    /**
     * Starts the executor's thread.
     */
    void start() {
        this.thread.start();
    }

    private void enqueue(@NotNull Runnable task) {
        synchronized (this.queue) {
            if (this.closed) {
                throw Exceptions.newIllegalStateException("The executor {0} is closed", this.thread.getName());
            }

            this.queue.add(task);
        }
    }

    private void runTasks() {
        try {
            while (true) {
                Runnable task;

                try {
                    task = this.queue.take();
                } catch (InterruptedException exception) {
                    // The thread ends only after the tasks given before the close.
                    continue;
                }

                if (task == STOP) {
                    return;
                }

                task.run();
            }
        } finally {
            this.scope.removeExecutor(this);
        }
    }


    /**
     * Closes the executor: the tasks given before the close still run, then the thread ends, and the close waits for it without being
     * interruptible, keeping the caller's interrupt flag. Later tasks are refused. A close from the executor's own thread does not wait. Closing
     * again does nothing.
     */
    @Override
    public void close() {
        this.stop();

        if (this.isCurrentThread()) {
            return;
        }

        boolean interrupted = false;

        while (true) {
            try {
                this.thread.join();

                break;
            } catch (InterruptedException exception) {
                interrupted = true;
            }
        }

        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Stops the executor without waiting for its thread: the tasks given before still run, then the thread ends. Later tasks are refused.
     * Stopping again does nothing.
     */
    void stop() {
        synchronized (this.queue) {
            if (this.closed) {
                return;
            }

            this.closed = true;
            this.queue.add(STOP);
        }
    }
}
