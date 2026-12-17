package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Holds the result of a task of a {@link WorkLane}. Cancelling it cancels the task ({@link ScopeTask#cancel}); its dependent stages run their
 * asynchronous steps on the lane by default, never on the common pool.
 *
 * @param <T> the type of the result
 */
final class TaskFuture<T> extends CompletableFuture<T> {
    private final @NotNull WorkLane lane;

    private volatile @Nullable ScopeTask task;

    /**
     * Creates a {@link TaskFuture} instance without task.
     *
     * @param lane the lane of the asynchronous steps of the dependent stages
     */
    TaskFuture(@NotNull WorkLane lane) {
        this.lane = lane;

        this.task = null;
    }

    /**
     * Sets the task that completes the future and that a cancel cancels.
     *
     * @param task the task
     */
    void setTask(@NotNull ScopeTask task) {
        this.task = task;
    }


    /**
     * Cancels the future and its task: a task that has not started never runs; a running task is interrupted if the argument allows it and its
     * lane is interruptible.
     *
     * @param mayInterruptIfRunning whether a running task may be interrupted
     * @return {@code true} if the future is cancelled now, {@code false} if it was completed before
     */
    @Override
    public boolean cancel(boolean mayInterruptIfRunning) {
        boolean cancelled = super.cancel(mayInterruptIfRunning);
        ScopeTask cancelledTask = this.task;

        if (cancelledTask != null) {
            cancelledTask.cancel(mayInterruptIfRunning);
        }

        return cancelled;
    }

    /**
     * Cancels the future only; its task was cancelled.
     */
    void cancelResult() {
        super.cancel(false);
    }

    /**
     * Returns the default executor of the asynchronous steps of the dependent stages.
     *
     * @return the lane of the future
     */
    @Override
    public @NotNull Executor defaultExecutor() {
        return this.lane;
    }

    /**
     * Creates a {@link TaskFuture} instance of a dependent stage that runs its asynchronous steps on the lane of the future.
     *
     * @param <U> the type of the stage's result
     * @return the created {@link TaskFuture} instance
     */
    @Override
    public <U> @NotNull CompletableFuture<U> newIncompleteFuture() {
        return new TaskFuture<>(this.lane);
    }
}
