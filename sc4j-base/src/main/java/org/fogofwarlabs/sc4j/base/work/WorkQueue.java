package org.fogofwarlabs.sc4j.base.work;

import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Holds the tasks of one thread that runs them itself, for example a thread that draws frames. Any thread hands it tasks through its lanes
 * ({@link #getLane}); the thread runs them in their order when it calls {@link #run}.
 */
public final class WorkQueue {
    private final @NotNull Queue<@NotNull Runnable> tasks;
    private final @NotNull AtomicInteger size;

    /**
     * Creates a {@link WorkQueue} instance without tasks.
     */
    public WorkQueue() {
        this.tasks = new ConcurrentLinkedQueue<>();
        this.size  = new AtomicInteger();
    }

    /**
     * Returns a lane whose tasks run in this queue. A closing scope drops its queued tasks, also durable ones: nothing may be left to run the
     * queue. Waiting for a task of the lane on the thread that runs the queue never ends.
     *
     * @param scope the scope of the tasks
     * @return a lane of the scope
     */
    public @NotNull WorkLane getLane(@NotNull WorkScope scope) {
        return new WorkLane(scope, this);
    }


    /**
     * Runs queued tasks on the calling thread, at least one if there is any, until the budget is spent. A task queued while this runs waits for
     * the next call.
     *
     * @param budget the time after which no further task starts
     * @return {@code true} if tasks are left, {@code false} otherwise
     */
    public boolean run(@NotNull Duration budget) {
        long start = System.nanoTime();
        long limit = budget.toNanos();

        for (int remaining = this.size.get(); remaining > 0; remaining--) {
            Runnable task = this.tasks.poll();

            if (task == null) {
                break;
            }

            this.size.decrementAndGet();
            task.run();

            if (System.nanoTime() - start >= limit) {
                break;
            }
        }

        return this.size.get() > 0;
    }

    /**
     * Adds a task behind the others. Any thread may call it.
     *
     * @param task the task, which handles its own failures
     */
    void add(@NotNull Runnable task) {
        this.size.incrementAndGet();
        this.tasks.add(task);
    }
}
