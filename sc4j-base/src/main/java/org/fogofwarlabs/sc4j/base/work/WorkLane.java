package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Supplier;

/**
 * Runs tasks of one scope on one pool of the work service: the blocking lane ({@link WorkScope#getBlocking()}) or the background lane
 * ({@link WorkScope#getBackground()}). The scope's close cancels the tasks that have not started and its scheduled tasks; it interrupts the
 * running tasks of the blocking lane, never those of the background lane, and waits for them up to the stop timeout. A lane of a
 * {@link WorkQueue} hands its tasks to the thread that runs the queue instead of a pool.
 * <p>
 * A task given without a future ({@link #execute}, {@link #executeDurable}, {@link #schedule}) logs its failure; a task with a future
 * ({@link #submit}, {@link #supply}) puts its failure into the future. As an {@link Executor} a lane plugs into
 * {@link CompletableFuture#supplyAsync(Supplier, Executor)} and {@link java.net.http.HttpClient.Builder#executor}. A view of a lane runs at most a
 * number of its tasks at a time, in their order ({@link #createLimited}, {@link #createSerial}). Submitting to a closed scope throws an
 * {@link IllegalStateException}, except through the {@link Executor} method, which throws a {@link RejectedExecutionException}.
 */
public final class WorkLane implements Executor {
    /**
     * Lets a number of the tasks of a view run at a time and queues the others in their order.
     */
    private static final class Limiter {
        private final int permits;

        private final @NotNull Queue<@NotNull Runnable> waiting;
        private int running;

        private Limiter(int permits) {
            this.permits = permits;

            this.waiting = new ArrayDeque<>();
            this.running = 0;
        }

        /**
         * Takes a permit for a task or queues it.
         *
         * @param task the task
         * @return {@code true} if the task holds a permit and runs now, {@code false} if it was queued
         */
        private synchronized boolean acquire(@NotNull Runnable task) {
            if (this.running < this.permits) {
                this.running++;

                return true;
            }

            this.waiting.add(task);

            return false;
        }

        /**
         * Hands the permit of an ended task to the next queued task, or returns it.
         *
         * @return the next task, which holds the permit, or {@code null} if none waits
         */
        private synchronized @Nullable Runnable release() {
            Runnable next = this.waiting.poll();

            if (next == null) {
                this.running--;
            }

            return next;
        }
    }


    private final @NotNull WorkScope scope;
    private final @NotNull LaneKind kind;
    private final @NotNull String name;

    private final @Nullable WorkQueue queue;
    private final @Nullable WorkLane base;
    private final @Nullable Limiter limiter;

    /**
     * Creates a {@link WorkLane} instance of a pool, without limit.
     *
     * @param scope the scope of the tasks
     * @param kind  the pool
     */
    WorkLane(@NotNull WorkScope scope, @NotNull LaneKind kind) {
        this(scope, kind, kind.getTitle(), null, null, null);
    }

    /**
     * Creates a {@link WorkLane} instance of a queue.
     *
     * @param scope the scope of the tasks
     * @param queue the queue whose thread runs the tasks
     */
    WorkLane(@NotNull WorkScope scope, @NotNull WorkQueue queue) {
        this(scope, LaneKind.QUEUE, LaneKind.QUEUE.getTitle(), queue, null, null);
    }

    private WorkLane(@NotNull WorkScope scope, @NotNull LaneKind kind, @NotNull String name,
                     @Nullable WorkQueue queue, @Nullable WorkLane base, @Nullable Limiter limiter) {
        this.scope = scope;
        this.kind  = kind;
        this.name  = name;

        this.queue   = queue;
        this.base    = base;
        this.limiter = limiter;
    }

    /**
     * @return the name of the lane, the label of the tasks given without one
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * @return the scope of the lane's tasks
     */
    public @NotNull WorkScope getScope() {
        return this.scope;
    }

    /**
     * Returns the most tasks of the lane that run at a time: the limit of a view if smaller, else the number of threads of the background
     * pool, {@code 1} for a lane of a queue, or {@link Integer#MAX_VALUE} for the blocking lane.
     *
     * @return the most tasks of the lane that run at a time
     */
    public int getParallelism() {
        Limiter currentLimiter = this.limiter;
        WorkLane currentBase = this.base;

        if (currentLimiter != null && currentBase != null) {
            return Math.min(currentLimiter.permits, currentBase.getParallelism());
        }

        return switch (this.kind) {
            case BLOCKING -> Integer.MAX_VALUE;
            case BACKGROUND -> this.scope.getService().getSettings().getBackgroundThreads();
            case QUEUE -> 1;
        };
    }


    /**
     * Runs a task labeled with the lane's name; a failure is logged.
     *
     * @param task the task
     * @throws RejectedExecutionException if the scope is closed
     */
    @Override
    public void execute(@NotNull Runnable task) {
        try {
            this.execute(this.name, task);
        } catch (IllegalStateException exception) {
            throw new RejectedExecutionException(exception.getMessage(), exception);
        }
    }

    /**
     * Runs a task; a failure is logged.
     *
     * @param label the label of the task, the name of its thread on the blocking lane
     * @param task  the task
     * @throws IllegalStateException if the scope is closed
     */
    public void execute(@NotNull String label, @NotNull Runnable task) {
        this.start(label, this.createLogged(label, task), false, null);
    }

    /**
     * Runs a task that the scope's close never cancels nor interrupts; the close waits for it up to the stop timeout. A failure is logged. A lane of
     * a {@link WorkQueue} treats it as any other task.
     *
     * @param label the label of the task, the name of its thread on the blocking lane
     * @param task  the task
     * @throws IllegalStateException if the scope is closed
     */
    public void executeDurable(@NotNull String label, @NotNull Runnable task) {
        this.start(label, this.createLogged(label, task), true, null);
    }

    /**
     * Runs a task that gives a result or throws.
     *
     * @param label the label of the task, the name of its thread on the blocking lane
     * @param task  the task
     * @param <T>   the type of the result
     * @return the future of the result, which holds the task's failure; cancelling it cancels the task
     * @throws IllegalStateException if the scope is closed
     */
    public <T> @NotNull CompletableFuture<T> submit(@NotNull String label, @NotNull Callable<T> task) {
        TaskFuture<T> future = new TaskFuture<>(this);

        this.start(label, () -> {
            try {
                future.complete(task.call());
            } catch (Throwable throwable) {
                future.completeExceptionally(throwable);
            }
        }, false, future);

        return future;
    }

    /**
     * Runs a task that gives a result.
     *
     * @param label the label of the task, the name of its thread on the blocking lane
     * @param task  the task
     * @param <T>   the type of the result
     * @return the future of the result, which holds the task's failure; cancelling it cancels the task
     * @throws IllegalStateException if the scope is closed
     */
    public <T> @NotNull CompletableFuture<T> supply(@NotNull String label, @NotNull Supplier<T> task) {
        return this.submit(label, task::get);
    }

    /**
     * Runs a task once after a delay; a failure is logged. The timer only hands the task to this lane.
     *
     * @param label the label of the task
     * @param delay the time until the task runs
     * @param task  the task
     * @return the scheduled task, which can be cancelled
     * @throws IllegalStateException    if the scope is closed
     * @throws IllegalArgumentException if the delay is negative
     */
    public @NotNull ScheduledWork schedule(@NotNull String label, @NotNull Duration delay, @NotNull Runnable task) {
        if (delay.isNegative()) {
            throw Exceptions.newIllegalArgumentException("Invalid delay: {0}", delay);
        }

        return this.scope.schedule(new ScheduledWork(this, label, task, null), delay);
    }

    /**
     * Runs a task again and again: first after a delay, then each time a delay after the previous run ended, until it is cancelled or the scope
     * closes. A failure is logged and the task runs again.
     *
     * @param label        the label of the task
     * @param initialDelay the time until the first run
     * @param delay        the time between the end of a run and the next run, positive
     * @param task         the task
     * @return the scheduled task, which can be cancelled
     * @throws IllegalStateException    if the scope is closed
     * @throws IllegalArgumentException if the first delay is negative or the delay between runs is not positive
     */
    public @NotNull ScheduledWork scheduleRepeating(@NotNull String label,
                                                    @NotNull Duration initialDelay, @NotNull Duration delay,
                                                    @NotNull Runnable task) {
        if (initialDelay.isNegative() || delay.isNegative() || delay.isZero()) {
            throw Exceptions.newIllegalArgumentException("Invalid delays: first {0}, then {1}", initialDelay, delay);
        }

        return this.scope.schedule(new ScheduledWork(this, label, task, delay), initialDelay);
    }

    /**
     * Creates a view of the lane that runs one task at a time, in the order the tasks were given.
     *
     * @param name the name of the view, the label of the tasks given without one
     * @return the created {@link WorkLane} instance
     */
    public @NotNull WorkLane createSerial(@NotNull String name) {
        return this.createLimited(name, 1);
    }

    /**
     * Creates a view of the lane that runs at most a number of tasks at a time; the others wait in the order they were given.
     *
     * @param name    the name of the view, the label of the tasks given without one
     * @param permits the most tasks that run at a time, at least {@code 1}
     * @return the created {@link WorkLane} instance
     * @throws IllegalArgumentException if the limit is less than {@code 1}
     */
    public @NotNull WorkLane createLimited(@NotNull String name, int permits) {
        if (permits < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid task limit: {0}", permits);
        }

        // A queue runs one task at a time in their order, so its view needs no limiter.
        return this.queue != null ? new WorkLane(this.scope, this.kind, name, this.queue, null, null)
                                  : new WorkLane(this.scope, this.kind, name, null, this, new Limiter(permits));
    }

    /**
     * Opens a group of tasks on this lane that are waited for together and whose unfinished tasks its close cancels.
     *
     * @param label the label of the group's tasks
     * @return the opened {@link TaskGroup} instance
     */
    public @NotNull TaskGroup openGroup(@NotNull String label) {
        return new TaskGroup(this, label);
    }


    /**
     * Lists a task in the scope and hands it to the pool, through the limits of the view.
     *
     * @param label   the label of the task
     * @param action  the work, which handles its own failures
     * @param durable whether the scope's close lets the task run and waits for it
     * @param future  the future the task completes, or {@code null} for none
     * @throws IllegalStateException if the scope is closed
     */
    private void start(@NotNull String label, @NotNull Runnable action, boolean durable, @Nullable TaskFuture<?> future) {
        ScopeTask task = new ScopeTask(this.scope, this.kind, label, action, durable && this.queue == null);

        if (future != null) {
            future.setTask(task);
            task.setFuture(future);
        }

        this.scope.addTask(task);
        this.dispatch(label, task);
    }

    /**
     * Hands a task to the pool once the view's limit lets it run.
     *
     * @param label the label of the task
     * @param task  the task
     */
    private void dispatch(@NotNull String label, @NotNull Runnable task) {
        Limiter currentLimiter = this.limiter;
        WorkLane currentBase = this.base;

        if (currentLimiter == null || currentBase == null) {
            if (this.queue != null) {
                this.queue.add(task);
            } else {
                this.scope.getService().dispatch(this.kind, label, task);
            }

            return;
        }

        // The permit passes from an ended task to the next queued one, which runs on the same thread.
        Runnable limited = () -> {
            Runnable body = task;

            while (body != null) {
                body.run();
                body = currentLimiter.release();

                // An interrupt meant for the ended task does not reach the next one.
                Thread.interrupted();
            }
        };

        if (currentLimiter.acquire(task)) {
            currentBase.dispatch(label, limited);
        }
    }

    /**
     * Creates a {@link Runnable} instance that runs a task and logs its failure.
     *
     * @param label the label of the task
     * @param task  the task
     * @return the created {@link Runnable} instance
     */
    private @NotNull Runnable createLogged(@NotNull String label, @NotNull Runnable task) {
        return () -> {
            try {
                task.run();
            } catch (Throwable throwable) {
                WorkService.logFailure(label, this.scope, throwable);
            }
        };
    }
}
