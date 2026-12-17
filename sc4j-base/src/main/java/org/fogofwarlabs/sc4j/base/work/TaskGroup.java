package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

/**
 * Forks tasks on a {@link WorkLane} that are waited for together ({@link #join}); its close cancels the forked tasks that have not ended,
 * with an interrupt on the blocking lane.
 */
public final class TaskGroup implements AutoCloseable {
    private final @NotNull WorkLane lane;
    private final @NotNull String label;

    private final @NotNull List<@NotNull CompletableFuture<?>> forked;
    private boolean closed;

    /**
     * Creates a {@link TaskGroup} instance.
     *
     * @param lane  the lane of the forked tasks
     * @param label the label of the forked tasks
     */
    TaskGroup(@NotNull WorkLane lane, @NotNull String label) {
        this.lane  = lane;
        this.label = label;

        this.forked = new ArrayList<>();
        this.closed = false;
    }


    /**
     * Forks a task that gives a result or throws.
     *
     * @param task the task
     * @param <T>  the type of the result
     * @return the future of the result, which holds the task's failure
     * @throws IllegalStateException if the group or the lane's scope is closed
     */
    public synchronized <T> @NotNull CompletableFuture<T> fork(@NotNull Callable<T> task) {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The task group {0} is closed", this.label);
        }

        CompletableFuture<T> future = this.lane.submit(this.label, task);

        this.forked.add(future);

        return future;
    }

    /**
     * Waits until every forked task ended, failed or was cancelled.
     *
     * @param timeout the longest wait
     * @return {@code true} if every forked task ended, {@code false} if the wait ran out
     * @throws InterruptedException if the wait is interrupted
     */
    public boolean join(@NotNull Duration timeout) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        List<CompletableFuture<?>> waited;

        synchronized (this) {
            waited = List.copyOf(this.forked);
        }

        for (CompletableFuture<?> future : waited) {
            try {
                future.get(Math.max(0L, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            } catch (ExecutionException | CancellationException exception) {
                // The task ended with a failure, which its future holds.
            } catch (TimeoutException exception) {
                return false;
            }
        }

        return true;
    }


    /**
     * Cancels the forked tasks that have not ended, with an interrupt on the blocking lane. Forking after the close throws. Closing again does
     * nothing.
     */
    @Override
    public void close() {
        List<CompletableFuture<?>> cancelled;

        synchronized (this) {
            this.closed = true;
            cancelled   = List.copyOf(this.forked);
        }

        for (CompletableFuture<?> future : cancelled) {
            future.cancel(true);
        }
    }
}
