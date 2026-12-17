package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runs one task of a {@link WorkLane} for its scope: the scope lists it from its submission to its end, cancels it at its close and waits for it.
 * A cancelled task that has not started never runs; a running task is interrupted only on an interruptible lane.
 */
final class ScopeTask implements Runnable {
    private static final int QUEUED = 0;
    private static final int RUNNING = 1;
    private static final int ENDED = 2;

    private final @NotNull WorkScope scope;
    private final @NotNull LaneKind kind;
    private final @NotNull String label;
    private final @NotNull Runnable action;
    private final boolean durable;

    private final @NotNull AtomicInteger state;
    private final @NotNull CountDownLatch ended;
    private volatile @Nullable Thread runner;
    private volatile @Nullable TaskFuture<?> future;

    /**
     * Creates a {@link ScopeTask} instance.
     *
     * @param scope   the scope of the task
     * @param kind    the pool of the task's lane
     * @param label   the label of the task
     * @param action  the work, which handles its own failures
     * @param durable whether the scope's close lets the task run and waits for it instead of cancelling it
     */
    ScopeTask(@NotNull WorkScope scope, @NotNull LaneKind kind, @NotNull String label, @NotNull Runnable action, boolean durable) {
        this.scope   = scope;
        this.kind    = kind;
        this.label   = label;
        this.action  = action;
        this.durable = durable;

        this.state  = new AtomicInteger(QUEUED);
        this.ended  = new CountDownLatch(1);
        this.runner = null;
        this.future = null;
    }

    /**
     * @return the label of the task
     */
    @NotNull String getLabel() {
        return this.label;
    }

    /**
     * @return {@code true} if the scope's close waits for the task instead of cancelling it, {@code false} otherwise
     */
    boolean isDurable() {
        return this.durable;
    }

    /**
     * @return {@code true} if the calling thread runs the task, {@code false} otherwise
     */
    boolean isRunningOnCurrentThread() {
        return this.runner == Thread.currentThread();
    }

    /**
     * @return {@code true} if the task ended or was cancelled before it started, {@code false} otherwise
     */
    boolean isEnded() {
        return this.ended.getCount() == 0;
    }

    /**
     * Sets the future that the task completes and that a cancel of the task cancels.
     *
     * @param future the future
     */
    void setFuture(@NotNull TaskFuture<?> future) {
        this.future = future;
    }


    /**
     * Runs the task unless it was cancelled before it started.
     */
    @Override
    public void run() {
        // The runner is known before the task counts as running, so a cancel that sees it running can interrupt it.
        this.runner = Thread.currentThread();

        if (!this.state.compareAndSet(QUEUED, RUNNING)) {
            this.runner = null;

            return;
        }

        try {
            this.action.run();
        } finally {
            this.runner = null;
            this.end();
        }
    }

    /**
     * Cancels the task: a task that has not started never runs and its future is cancelled; the future of a running task is cancelled, and its
     * thread is interrupted if the caller allows it and the lane is interruptible.
     *
     * @param interrupt whether a running task may be interrupted
     */
    void cancel(boolean interrupt) {
        TaskFuture<?> cancelled = this.future;

        if (this.state.compareAndSet(QUEUED, ENDED)) {
            if (cancelled != null) {
                cancelled.cancelResult();
            }

            this.scope.removeTask(this);
            this.ended.countDown();

            return;
        }

        if (this.state.get() != RUNNING) {
            return;
        }

        if (cancelled != null) {
            cancelled.cancelResult();
        }

        Thread thread = this.runner;

        if (interrupt && this.kind.isInterruptible() && thread != null) {
            thread.interrupt();
        }
    }

    /**
     * Waits until the task ended or was cancelled.
     *
     * @param nanoseconds the longest wait
     * @return {@code true} if the task ended, {@code false} if the wait ran out
     * @throws InterruptedException if the wait is interrupted
     */
    boolean await(long nanoseconds) throws InterruptedException {
        return this.ended.await(nanoseconds, TimeUnit.NANOSECONDS);
    }

    private void end() {
        this.state.set(ENDED);
        this.scope.removeTask(this);
        this.ended.countDown();
    }
}
