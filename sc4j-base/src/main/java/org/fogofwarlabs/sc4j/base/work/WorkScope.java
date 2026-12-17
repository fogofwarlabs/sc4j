package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Holds a lifetime of a work service: the tasks, scheduled tasks, dedicated threads, executors and child scopes started in it. Its lanes are
 * views of the service's shared pools bound to it ({@link #getBlocking()}, {@link #getBackground()}, {@link #getCompute()}); its dedicated
 * threads are its own ({@link #startThread}, {@link #startLoop}, {@link #startExecutor}).
 * <p>
 * The close stops everything the scope started: it closes the children in reverse open order, cancels the tasks that have not started and the
 * scheduled tasks, interrupts the running tasks of the blocking lane (never those of the background and compute lanes), requests the stop of
 * the dedicated threads and interrupts them, and closes the executors. Then it waits up to the stop timeout for the running work, the durable
 * tasks included, which it never cancels; what still runs is logged. Closing a child never affects its parent. Objects that own resources
 * still close them themselves; the scope only makes sure that no thread outlives it.
 */
public final class WorkScope implements AutoCloseable {
    private static final @NotNull Logger LOGGER = Logger.of(WorkScope.class);
    private static final @NotNull String PATH_SEPARATOR = "/";

    private final @NotNull WorkService service;
    private final @Nullable WorkScope parent;
    private final @NotNull String name;

    private final @NotNull WorkLane blocking;
    private final @NotNull WorkLane background;
    private final @NotNull ComputeLane compute;

    private final @NotNull Object lock;
    private final @NotNull List<@NotNull WorkScope> children;
    private final @NotNull Set<@NotNull ScopeTask> tasks;
    private final @NotNull Set<@NotNull ScheduledWork> scheduled;
    private final @NotNull Set<@NotNull ServiceThread> threads;
    private final @NotNull Set<@NotNull DedicatedExecutor> executors;
    private volatile boolean closed;

    /**
     * Creates a {@link WorkScope} instance.
     *
     * @param service the work service
     * @param parent  the parent scope, or {@code null} for the root
     * @param name    the path of the scope, such as {@code process/mod/client}
     */
    WorkScope(@NotNull WorkService service, @Nullable WorkScope parent, @NotNull String name) {
        this.service = service;
        this.parent  = parent;
        this.name    = name;

        this.blocking   = new WorkLane(this, LaneKind.BLOCKING);
        this.background = new WorkLane(this, LaneKind.BACKGROUND);
        this.compute    = new ComputeLane(this);

        this.lock      = new Object();
        this.children  = new ArrayList<>();
        this.tasks     = new LinkedHashSet<>();
        this.scheduled = new LinkedHashSet<>();
        this.threads   = new LinkedHashSet<>();
        this.executors = new LinkedHashSet<>();
        this.closed    = false;
    }

    /**
     * @return the path of the scope from the root, such as {@code process/mod/client/game}
     */
    public @NotNull String getName() {
        return this.name;
    }

    /**
     * Returns the blocking lane of the scope: one virtual thread per task, named by the task's label, for file and network I/O, HTTP, process
     * waits and socket loops. Native-heavy work never runs here, because a native frame pins the carrier thread.
     *
     * @return the blocking lane
     */
    public @NotNull WorkLane getBlocking() {
        return this.blocking;
    }

    /**
     * Returns the background lane of the scope: the service's bounded pool of platform threads below normal priority, for decode, parse and
     * prepare work that the frame or simulation thread must not wait behind. Its tasks are never interrupted.
     *
     * @return the background lane
     */
    public @NotNull WorkLane getBackground() {
        return this.background;
    }

    /**
     * Returns the compute lane of the scope: data-parallel work that the caller waits for.
     *
     * @return the compute lane
     */
    public @NotNull ComputeLane getCompute() {
        return this.compute;
    }

    /**
     * @return {@code true} if the scope is closed, {@code false} otherwise
     */
    public boolean isClosed() {
        return this.closed;
    }

    /**
     * @return the work service of the scope
     */
    @NotNull WorkService getService() {
        return this.service;
    }


    /**
     * Opens a child scope, which the close of this scope closes.
     *
     * @param childName the name of the child, added to this scope's path
     * @return the opened {@link WorkScope} instance
     * @throws IllegalStateException if the scope is closed
     */
    public @NotNull WorkScope openChild(@NotNull String childName) {
        WorkScope child = new WorkScope(this.service, this, this.name + PATH_SEPARATOR + childName);

        synchronized (this.lock) {
            this.requireOpen();
            this.children.add(child);
        }

        return child;
    }

    /**
     * Starts a dedicated thread that runs a body once.
     *
     * @param spec the spec of the thread
     * @param body the body
     * @return the started thread
     * @throws IllegalStateException if the scope is closed
     */
    public @NotNull ServiceThread startThread(@NotNull ThreadSpec spec, @NotNull Runnable body) {
        ServiceThread thread = new OneShotThread(this, spec, body);

        this.addThread(thread);
        thread.start();

        return thread;
    }

    /**
     * Starts a dedicated thread that runs a step, then sleeps a period, until it is stopped. An {@link InterruptedException} of a step ends the
     * loop; another failure is logged and the loop goes on.
     *
     * @param spec   the spec of the thread
     * @param period the sleep after each step
     * @param loop   the step
     * @return the started loop
     * @throws IllegalStateException if the scope is closed
     */
    public @NotNull ServiceThread startLoop(@NotNull ThreadSpec spec, @NotNull Duration period, @NotNull ServiceLoop loop) {
        ServiceThread thread = this.service.createLoop(this, spec, period, loop);

        this.addThread(thread);
        thread.start();

        return thread;
    }

    /**
     * Starts an executor that runs tasks one at a time on a dedicated thread.
     *
     * @param spec the spec of the thread
     * @return the started executor
     * @throws IllegalStateException if the scope is closed
     */
    public @NotNull DedicatedExecutor startExecutor(@NotNull ThreadSpec spec) {
        DedicatedExecutor executor = new DedicatedExecutor(this, spec);

        synchronized (this.lock) {
            this.requireOpen();
            this.executors.add(executor);
        }

        executor.start();

        return executor;
    }


    /**
     * Throws unless the scope is open.
     *
     * @throws IllegalStateException if the scope is closed
     */
    void requireOpen() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The work scope {0} is closed", this.name);
        }
    }

    /**
     * Lists a task of the scope.
     *
     * @param task the task
     * @throws IllegalStateException if the scope is closed
     */
    void addTask(@NotNull ScopeTask task) {
        synchronized (this.lock) {
            this.requireOpen();
            this.tasks.add(task);
        }
    }

    /**
     * Removes an ended or cancelled task.
     *
     * @param task the task
     */
    void removeTask(@NotNull ScopeTask task) {
        synchronized (this.lock) {
            this.tasks.remove(task);
        }
    }

    /**
     * Lists a scheduled task of the scope and hands it to the timer.
     *
     * @param work  the scheduled task
     * @param delay the time until its first run
     * @return the scheduled task
     * @throws IllegalStateException if the scope is closed
     */
    @NotNull ScheduledWork schedule(@NotNull ScheduledWork work, @NotNull Duration delay) {
        synchronized (this.lock) {
            this.requireOpen();
            this.scheduled.add(work);
        }

        this.service.schedule(work, delay);

        return work;
    }

    /**
     * Removes a scheduled task that was cancelled or ran its only run.
     *
     * @param work the scheduled task
     */
    void removeScheduled(@NotNull ScheduledWork work) {
        synchronized (this.lock) {
            this.scheduled.remove(work);
        }
    }

    /**
     * Removes a dedicated thread that ended.
     *
     * @param thread the thread
     */
    void removeThread(@NotNull ServiceThread thread) {
        synchronized (this.lock) {
            this.threads.remove(thread);
        }
    }

    /**
     * Removes an executor whose thread ended.
     *
     * @param executor the executor
     */
    void removeExecutor(@NotNull DedicatedExecutor executor) {
        synchronized (this.lock) {
            this.executors.remove(executor);
        }
    }

    private void addThread(@NotNull ServiceThread thread) {
        synchronized (this.lock) {
            this.requireOpen();
            this.threads.add(thread);
        }
    }

    private void removeChild(@NotNull WorkScope child) {
        synchronized (this.lock) {
            this.children.remove(child);
        }
    }

    /**
     * Waits up to the stop timeout for the running tasks, dedicated threads and executor threads, except the work of the calling thread.
     *
     * @param openTasks     the tasks listed at the close
     * @param openThreads   the dedicated threads listed at the close
     * @param openExecutors the executors listed at the close
     * @param deadline      the end of the wait, in {@link System#nanoTime()}
     * @return the names of the work that still runs after the wait
     */
    private @NotNull List<@NotNull String> awaitWork(@NotNull List<@NotNull ScopeTask> openTasks,
                                                     @NotNull List<@NotNull ServiceThread> openThreads,
                                                     @NotNull List<@NotNull DedicatedExecutor> openExecutors,
                                                     long deadline) {
        List<String> running = new ArrayList<>();
        boolean interrupted = false;

        for (ScopeTask task : openTasks) {
            try {
                if (!task.isRunningOnCurrentThread() && !task.await(Math.max(0L, deadline - System.nanoTime()))) {
                    running.add(task.getLabel());
                }
            } catch (InterruptedException exception) {
                interrupted = true;

                if (!task.isEnded()) {
                    running.add(task.getLabel());
                }
            }
        }

        List<ServiceThread> joined = new ArrayList<>(openThreads);

        for (DedicatedExecutor executor : openExecutors) {
            joined.add(executor.getThread());
        }

        for (ServiceThread thread : joined) {
            try {
                if (!thread.isCurrent() && !thread.join(Duration.ofNanos(Math.max(0L, deadline - System.nanoTime())))) {
                    running.add(thread.getName());
                }
            } catch (InterruptedException exception) {
                interrupted = true;

                if (thread.isAlive()) {
                    running.add(thread.getName());
                }
            }
        }

        if (interrupted) {
            Thread.currentThread().interrupt();
        }

        return running;
    }


    /**
     * Closes the scope and stops everything started in it, as the class describes; waits up to the stop timeout and logs the work that still
     * runs. Closing again does nothing.
     */
    @Override
    public void close() {
        List<WorkScope> openChildren;

        synchronized (this.lock) {
            if (this.closed) {
                return;
            }

            this.closed = true;

            openChildren = new ArrayList<>(this.children);
        }

        for (WorkScope child : openChildren.reversed()) {
            child.close();
        }

        List<ScopeTask> openTasks;
        List<ScheduledWork> openScheduled;
        List<ServiceThread> openThreads;
        List<DedicatedExecutor> openExecutors;

        synchronized (this.lock) {
            openTasks     = new ArrayList<>(this.tasks);
            openScheduled = new ArrayList<>(this.scheduled);
            openThreads   = new ArrayList<>(this.threads);
            openExecutors = new ArrayList<>(this.executors);
        }

        for (ScheduledWork work : openScheduled) {
            work.cancel();
        }

        for (ScopeTask task : openTasks) {
            if (!task.isDurable()) {
                task.cancel(true);
            }
        }

        for (ServiceThread thread : openThreads) {
            thread.requestStop();

            if (!thread.isCurrent()) {
                thread.interrupt();
            }
        }

        for (DedicatedExecutor executor : openExecutors) {
            executor.close();
        }

        Duration timeout = this.service.getSettings().getStopTimeout();
        List<String> running = this.awaitWork(openTasks, openThreads, openExecutors, System.nanoTime() + timeout.toNanos());

        if (!running.isEmpty()) {
            LOGGER.warning("WORK: {0} closed, still running after {1} ms: {2}", this.name, timeout.toMillis(), running);
        }

        if (this.parent != null) {
            this.parent.removeChild(this);
        }
    }
}
