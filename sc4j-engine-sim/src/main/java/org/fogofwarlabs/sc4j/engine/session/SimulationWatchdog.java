package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.ServiceThread;
import org.fogofwarlabs.sc4j.base.work.ThreadSpec;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;

/**
 * Watches the simulation ticks for a tick that does not return. When one tick has run longer than the stall time, a dedicated loop of the
 * watchdog's work scope logs the simulation thread's stack once at {@code WARN} as {@code SIM STALL} and runs the stall listener
 * ({@link #setStallListener}), for example {@link org.fogofwarlabs.sc4j.engine.replay.ReplayAutosave#saveStalled}. The loop has a thread of its
 * own, so it keeps running while the simulation thread or any pool is stuck.
 * <p>
 * The simulation thread marks each tick with {@link #begin} and {@link #end}; the watchdog never touches the game. Its loop starts with the
 * first tick and stops with {@link #close} or the close of its scope.
 */
public final class SimulationWatchdog implements AutoCloseable {
    /**
     * The time a tick may run before it counts as stalled.
     */
    public static final long DEFAULT_STALL_MILLISECONDS = 5_000;
    /**
     * The period of the watchdog's check.
     */
    public static final long DEFAULT_CHECK_MILLISECONDS = 1_000;

    private static final @NotNull Logger LOGGER = Logger.of(SimulationWatchdog.class);
    private static final @NotNull String THREAD_NAME = "sim-stall-watchdog";
    private static final long NANOSECONDS_PER_MILLISECOND = 1_000_000L;

    /**
     * Logs the stack of a stalled simulation thread.
     *
     * @param thread       the simulation thread
     * @param currentTick  the stalled tick
     * @param milliseconds how long the tick has run
     */
    private static void report(@NotNull Thread thread, long currentTick, long milliseconds) {
        StringBuilder stack = new StringBuilder();

        for (StackTraceElement element : thread.getStackTrace()) {
            stack.append(System.lineSeparator()).append("    at ").append(element);
        }

        LOGGER.warning("SIM STALL: tick {0} has run {1} ms on thread {2}{3}", currentTick, milliseconds, thread.getName(), stack);
    }


    private final @NotNull WorkScope work;
    private final long stallNanoseconds;
    private final long checkMilliseconds;

    private volatile @Nullable Thread simulationThread;
    /**
     * The start of the running tick, {@code 0} between ticks.
     */
    private volatile long tickStartNanoseconds;
    private volatile long tick;

    private volatile @Nullable Runnable stallListener;

    private long reportedTickStartNanoseconds;
    /**
     * Whether the watchdog loop is started or the watchdog is closed.
     */
    private volatile boolean started;
    private @Nullable ServiceThread watchdog;

    /**
     * Creates a {@link SimulationWatchdog} instance with the default stall time and check period.
     *
     * @param work the scope of the watchdog's loop
     */
    public SimulationWatchdog(@NotNull WorkScope work) {
        this(work, DEFAULT_STALL_MILLISECONDS, DEFAULT_CHECK_MILLISECONDS);
    }

    /**
     * Creates a {@link SimulationWatchdog} instance.
     *
     * @param work              the scope of the watchdog's loop
     * @param stallMilliseconds the time a tick may run before it counts as stalled
     * @param checkMilliseconds the period of the watchdog's check
     * @throws IllegalArgumentException if a time is not positive
     */
    public SimulationWatchdog(@NotNull WorkScope work, long stallMilliseconds, long checkMilliseconds) {
        if (stallMilliseconds <= 0 || checkMilliseconds <= 0) {
            throw Exceptions.newIllegalArgumentException("Invalid watchdog times: stall {0} ms, check {1} ms", stallMilliseconds, checkMilliseconds);
        }

        this.work              = work;
        this.stallNanoseconds  = stallMilliseconds * NANOSECONDS_PER_MILLISECOND;
        this.checkMilliseconds = checkMilliseconds;

        this.simulationThread     = null;
        this.tickStartNanoseconds = 0;
        this.tick                 = 0;

        this.stallListener = null;

        this.reportedTickStartNanoseconds = 0;
        this.started                      = false;
        this.watchdog                     = null;
    }

    /**
     * Sets what runs once per stalled tick after its report, on the watchdog thread.
     *
     * @param listener the listener, or {@code null} for none
     */
    public void setStallListener(@Nullable Runnable listener) {
        this.stallListener = listener;
    }

    /**
     * Marks the start of a simulation tick on the calling thread, starting the watchdog loop on first use.
     *
     * @param currentTick the tick about to run
     */
    public void begin(long currentTick) {
        if (!this.started) {
            this.start();
        }

        this.simulationThread = Thread.currentThread();
        this.tick             = currentTick;

        long now = System.nanoTime();

        this.tickStartNanoseconds = now == 0 ? 1 : now;
    }

    /**
     * Marks the end of the running simulation tick.
     */
    public void end() {
        this.tickStartNanoseconds = 0;
    }

    private synchronized void start() {
        if (this.started) {
            return;
        }

        this.started  = true;
        this.watchdog = this.work.startLoop(ThreadSpec.named(THREAD_NAME), Duration.ofMillis(this.checkMilliseconds), this::check);
    }

    private void check() {
        long observedTickStartNanoseconds = this.tickStartNanoseconds;
        Thread thread = this.simulationThread;

        if (observedTickStartNanoseconds == 0 || thread == null ||
            observedTickStartNanoseconds == this.reportedTickStartNanoseconds ||
            System.nanoTime() - observedTickStartNanoseconds < this.stallNanoseconds) {
            return;
        }

        this.reportedTickStartNanoseconds = observedTickStartNanoseconds;

        report(thread, this.tick, (System.nanoTime() - observedTickStartNanoseconds) / NANOSECONDS_PER_MILLISECOND);

        Runnable listener = this.stallListener;

        if (listener != null) {
            try {
                listener.run();
            } catch (RuntimeException exception) {
                LOGGER.warning("SIM STALL listener failed: {0}", exception);
            }
        }
    }

    /**
     * Stops the watchdog loop; later ticks are not watched.
     */
    @Override
    public void close() {
        ServiceThread stopped;

        synchronized (this) {
            stopped = this.watchdog;

            this.started  = true;
            this.watchdog = null;
        }

        if (stopped != null) {
            stopped.stop();
        }
    }
}
