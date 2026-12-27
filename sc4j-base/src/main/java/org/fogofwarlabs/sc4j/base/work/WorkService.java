package org.fogofwarlabs.sc4j.base.work;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Owns every thread of a process: the shared pools and the dedicated threads of its scopes. The program's main creates one
 * ({@link #create}), hands scopes of its root ({@link #getRoot()}) to the objects it creates and closes it last.
 * <p>
 * The pools are the blocking lane (one virtual thread per task), the background lane (platform threads below normal priority, named
 * {@code sc4j-background-N}), the compute lane (a private fork-join pool, named {@code sc4j-compute-N}) and the timer ({@code sc4j-timer}),
 * which only hands scheduled tasks to their lane. Every thread of the service is a daemon, so a missed close never keeps the process alive.
 */
public abstract class WorkService implements AutoCloseable {
    private static final @NotNull Logger LOGGER = Logger.of(WorkService.class);
    private static final @NotNull String ROOT_SCOPE_NAME = "process";
    private static final @NotNull String NUMBER_SEPARATOR = "-";
    private static final @NotNull String SHUTDOWN_THREAD_NAME = "sc4j-shutdown";

    /**
     * Creates a {@link WorkService} instance with pools of the given sizes. No thread starts before work needs it.
     *
     * @param settings the sizes of the pools and the stop timeout of the scopes
     * @return the created {@link WorkService} instance
     */
    public static @NotNull WorkService create(@NotNull WorkSettings settings) {
        return new PooledWorkService(settings);
    }

    /**
     * Logs the failure of a task as a warning, and its stack trace at debug level.
     *
     * @param label     the label of the task
     * @param scope     the scope of the task
     * @param throwable the failure
     */
    static void logFailure(@NotNull String label, @NotNull WorkScope scope, @NotNull Throwable throwable) {
        WorkService.logFailure(label + " failed in " + scope.getName(), throwable);
    }

    /**
     * Logs a failure as a warning, and its stack trace at debug level.
     *
     * @param what      what failed, such as {@code "thread sc4j-timer ended"}
     * @param throwable the failure
     */
    static void logFailure(@NotNull String what, @NotNull Throwable throwable) {
        LOGGER.warning("WORK: {0}: {1}", what, throwable);

        if (LOGGER.isEnabled(LogLevel.DEBUG)) {
            LOGGER.exception(LogLevel.DEBUG, throwable, "WORK: {0}", what);
        }
    }

    /**
     * Rethrows a {@link RuntimeException} or an {@link Error} as is and returns any other failure as the checked type, for the caller to throw.
     *
     * @param failure the failure of a task
     * @param <E>     the type of the checked failure
     * @return the failure as the checked type
     */
    @SuppressWarnings("unchecked")
    static <E extends Exception> @NotNull E rethrowUnchecked(@NotNull Throwable failure) {
        if (failure instanceof RuntimeException runtimeException) {
            throw runtimeException;
        }

        if (failure instanceof Error error) {
            throw error;
        }

        return (E) failure;
    }


    private final @NotNull WorkSettings settings;
    private final @NotNull Map<@NotNull String, @NotNull AtomicInteger> threadNumbers;

    private final @NotNull WorkScope root;

    private final @NotNull AtomicReference<@Nullable Thread> shutdownHook;

    /**
     * Creates a {@link WorkService} instance with its root scope.
     *
     * @param settings the sizes of the pools and the stop timeout of the scopes
     */
    WorkService(@NotNull WorkSettings settings) {
        this.settings      = settings;
        this.threadNumbers = new ConcurrentHashMap<>();

        this.root = new WorkScope(this, null, ROOT_SCOPE_NAME);

        this.shutdownHook = new AtomicReference<>();
    }

    /**
     * @return the sizes of the pools and the stop timeout of the scopes
     */
    public @NotNull WorkSettings getSettings() {
        return this.settings;
    }

    /**
     * @return the process scope, the root of every other scope of the service
     */
    public @NotNull WorkScope getRoot() {
        return this.root;
    }


    /**
     * Closes the service when the JVM shuts down: registers a shutdown hook, named {@value #SHUTDOWN_THREAD_NAME}, that closes it
     * ({@link #close()}). The close of the shutdown waits for the work of the scopes up to the stop timeout, like any close. A service closed
     * before removes its hook. Calling it again does nothing.
     */
    public void closeOnShutdown() {
        Thread hook = Thread.ofPlatform().name(SHUTDOWN_THREAD_NAME).unstarted(this::close);

        if (this.shutdownHook.compareAndSet(null, hook)) {
            Runtime.getRuntime().addShutdownHook(hook);
        }
    }


    /**
     * Runs a task on a pool.
     *
     * @param kind  the pool
     * @param label the label of the task, the name of its thread on the blocking pool
     * @param task  the task
     */
    abstract void dispatch(@NotNull LaneKind kind, @NotNull String label, @NotNull Runnable task);

    /**
     * Hands a scheduled task to the timer.
     *
     * @param work  the scheduled task
     * @param delay the time until the task runs
     */
    abstract void schedule(@NotNull ScheduledWork work, @NotNull Duration delay);

    /**
     * @return the number of threads that run the indexes of a compute call, the caller included
     */
    abstract int getComputeParallelism();

    /**
     * Runs a helper of a compute call on the compute pool.
     *
     * @param helper the helper
     */
    abstract void executeCompute(@NotNull Runnable helper);

    /**
     * @return {@code true} if the calling thread is a thread of the compute pool, {@code false} otherwise
     */
    abstract boolean isComputeThread();

    /**
     * Creates an unstarted {@link ServiceThread} instance for the loop of a scope, which runs a step, then sleeps a period, until it is stopped.
     *
     * @param scope  the scope of the loop
     * @param spec   the spec of the loop's thread
     * @param period the sleep after each step
     * @param loop   the step
     * @return the created {@link ServiceThread} instance
     */
    abstract @NotNull ServiceThread createLoop(@NotNull WorkScope scope, @NotNull ThreadSpec spec,
                                               @NotNull Duration period, @NotNull ServiceLoop loop);

    /**
     * Shuts the pools down after the root scope closed.
     */
    abstract void closePools();

    /**
     * Creates an unstarted platform daemon {@link Thread} instance for a dedicated thread, with the spec's name, priority and stack size and
     * a handler that logs what ends it.
     *
     * @param spec the spec of the thread
     * @param body the body of the thread
     * @return the created {@link Thread} instance
     */
    @NotNull Thread createThread(@NotNull ThreadSpec spec, @NotNull Runnable body) {
        String name = spec.getName();

        if (spec.isNumbered()) {
            name += NUMBER_SEPARATOR + this.threadNumbers.computeIfAbsent(name, key -> new AtomicInteger()).incrementAndGet();
        }

        Thread.Builder.OfPlatform builder = Thread.ofPlatform().name(name).daemon(true).priority(spec.getPriority().getValue());

        if (spec.getStackSize() != ThreadSpec.DEFAULT_STACK_SIZE) {
            builder.stackSize(spec.getStackSize());
        }

        builder.uncaughtExceptionHandler((thread, throwable) -> WorkService.logFailure("thread " + thread.getName() + " ended", throwable));

        return builder.unstarted(body);
    }


    /**
     * Closes the root scope, which closes every scope of the service and waits for their work up to the stop timeout, then shuts the pools
     * down, and removes the shutdown hook of {@link #closeOnShutdown()} unless the JVM shuts down. Closing again does nothing.
     */
    @Override
    public void close() {
        Thread hook = this.shutdownHook.get();

        this.root.close();
        this.closePools();

        if (hook != null && hook != Thread.currentThread()) {
            try {
                Runtime.getRuntime().removeShutdownHook(hook);
            } catch (IllegalStateException exception) {
                // The JVM shuts down; the hook runs or has run.
            }
        }
    }
}
