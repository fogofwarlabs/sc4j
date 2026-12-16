package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.concurrent.Future;

/**
 * Holds a task that a {@link WorkLane} runs after a delay, once or again and again ({@link WorkLane#schedule},
 * {@link WorkLane#scheduleRepeating}). The timer only hands the task to its lane when it is due. Cancelling it, or closing its scope, stops the
 * runs that have not started.
 */
public final class ScheduledWork {
    private final @NotNull WorkLane lane;
    private final @NotNull String label;
    private final @NotNull Runnable task;
    private final @Nullable Duration repeatDelay;

    private volatile boolean cancelled;
    private @Nullable Future<?> timer;

    /**
     * Creates a {@link ScheduledWork} instance.
     *
     * @param lane        the lane that runs the task
     * @param label       the label of the task
     * @param task        the task
     * @param repeatDelay the time between the end of a run and the next run, or {@code null} for a task that runs once
     */
    ScheduledWork(@NotNull WorkLane lane, @NotNull String label, @NotNull Runnable task, @Nullable Duration repeatDelay) {
        this.lane        = lane;
        this.label       = label;
        this.task        = task;
        this.repeatDelay = repeatDelay;

        this.cancelled = false;
        this.timer     = null;
    }

    /**
     * @return the label of the task
     */
    public @NotNull String getLabel() {
        return this.label;
    }

    /**
     * @return {@code true} if the task was cancelled or its scope closed, {@code false} otherwise
     */
    public boolean isCancelled() {
        return this.cancelled;
    }

    /**
     * Sets the timer's handle of the next run, which a cancel cancels.
     *
     * @param timer the handle
     */
    synchronized void setTimer(@NotNull Future<?> timer) {
        this.timer = timer;

        if (this.cancelled) {
            timer.cancel(false);
        }
    }


    /**
     * Cancels the runs that have not started; a running run ends normally. Cancelling again does nothing.
     */
    public void cancel() {
        Future<?> current;

        synchronized (this) {
            if (this.cancelled) {
                return;
            }

            this.cancelled = true;
            current        = this.timer;
        }

        if (current != null) {
            current.cancel(false);
        }

        this.lane.getScope().removeScheduled(this);
    }

    /**
     * Hands the due task to its lane; a repeating task is scheduled again after its run.
     */
    void fire() {
        if (this.cancelled) {
            return;
        }

        try {
            this.lane.execute(this.label, () -> {
                try {
                    this.task.run();
                } finally {
                    this.scheduleNext();
                }
            });
        } catch (IllegalStateException exception) {
            // The scope closed while the task was due; its close cancels this task.
            this.cancel();
        }
    }

    private void scheduleNext() {
        Duration delay = this.repeatDelay;

        if (delay != null && !this.cancelled) {
            this.lane.getScope().getService().schedule(this, delay);
        }

        if (delay == null) {
            this.lane.getScope().removeScheduled(this);
        }
    }
}
