package org.fogofwarlabs.sc4j.engine.client.scene;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Runs {@link LoadingTask}s one after another on the render thread in time slices. The client's main loop calls {@link #advance(long)} once per frame
 * while {@link #isLoading()} and draws the loading screen from {@link #getTitle()} and {@link #getProgress()} or {@link #getQueueProgress()}.
 */
public final class LoadingService {
    private final @NotNull Deque<LoadingTask> queue;

    private @Nullable LoadingTask current;
    private float progress;
    private int finishedCount;

    /**
     * Creates a {@link LoadingService} instance.
     */
    public LoadingService() {
        this.queue = new ArrayDeque<>();

        this.current       = null;
        this.progress      = 0;
        this.finishedCount = 0;
    }

    /**
     * @return {@code true} if a task is running or queued, {@code false} otherwise
     */
    public boolean isLoading() {
        return this.current != null;
    }

    /**
     * @return the progress of the running task from {@code 0} to {@code 1}, or {@code 1} when idle
     */
    public float getProgress() {
        return this.current == null ? 1 : this.progress;
    }

    /**
     * @return the progress of the tasks run since the service was last idle, the running and the queued ones included, from {@code 0} to {@code 1}, or {@code 1} when idle
     */
    public float getQueueProgress() {
        if (this.current == null) {
            return 1;
        }

        return (this.finishedCount + this.progress) / (this.finishedCount + 1 + this.queue.size());
    }

    /**
     * @return the title of the running task, or {@code null} when idle
     */
    public @Nullable String getTitle() {
        return this.current == null ? null : this.current.getTitle();
    }


    /**
     * Starts a task, cancelling the running and queued ones.
     *
     * @param task the task
     */
    public void start(@NotNull LoadingTask task) {
        this.cancel();

        this.current  = task;
        this.progress = 0;
    }

    /**
     * Queues a task after the running one, or starts it when idle.
     *
     * @param task the task
     */
    public void enqueue(@NotNull LoadingTask task) {
        if (this.current == null) {
            this.current       = task;
            this.progress      = 0;
            this.finishedCount = 0;
        } else {
            this.queue.addLast(task);
        }
    }

    /**
     * Advances the running task within a time budget; a finished task is replaced by the next queued one within the same budget.
     *
     * @param budgetNanoseconds the render-thread time for this frame in nanoseconds
     */
    public void advance(long budgetNanoseconds) {
        long deadline = System.nanoTime() + budgetNanoseconds;

        while (this.current != null) {
            long remaining = deadline - System.nanoTime();

            if (remaining <= 0) {
                return;
            }

            this.progress = Math.max(0, Math.min(1, this.current.advance(remaining)));

            if (!this.current.isFinished()) {
                return;
            }

            this.finishedCount++;
            this.current  = this.queue.pollFirst();
            this.progress = 0;
        }
    }

    /**
     * Cancels the running and queued tasks.
     */
    public void cancel() {
        if (this.current != null) {
            this.current.cancel();
        }

        for (LoadingTask task : this.queue) {
            task.cancel();
        }

        this.queue.clear();
        this.current       = null;
        this.finishedCount = 0;
    }
}
