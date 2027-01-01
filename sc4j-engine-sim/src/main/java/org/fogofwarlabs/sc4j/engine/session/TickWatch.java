package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.ServiceThread;
import org.fogofwarlabs.sc4j.base.work.ThreadSpec;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.engine.game.tick.TickRunner;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Watches the running tick of the game shown on a {@link GameStage} on a thread of its own.
 * <p>
 * A tick that still runs after {@value #STALL_MILLIS} ms is logged once as {@code SIM STALL} with the stack of the thread that runs it, and
 * {@link Listener#onTickStalled} is called. If the ticks have a time limit, the watch requests the end of a tick that exceeds it
 * ({@link TickRunner#requestStop}); if the tick still runs after the limit elapsed a second time, {@link Listener#onStopIgnored} is called once.
 * <p>
 * The watch neither reports nor ends a tick for which {@link TickRunner#refuseStop()} was called, for example while a debugger holds the scripts of
 * the game.
 * <p>
 * The watch reads the running tick at intervals. The time of a tick counts from the first read that finds it, so no tick ends before its limit. It
 * includes the commands and the phases of the tick, and not the listeners that are called after them.
 */
public final class TickWatch implements AutoCloseable {
    /**
     * The time in milliseconds after which a running tick is reported as stalled.
     */
    public static final long STALL_MILLIS = 5_000L;

    private static final @NotNull Logger LOGGER = Logger.of(TickWatch.class);
    private static final @NotNull String THREAD_NAME = "tick-watch";

    /**
     * The number of checks within one time limit.
     */
    private static final long CHECKS_PER_LIMIT = 8L;
    private static final long MINIMUM_PERIOD_MILLIS = 1L;
    private static final long MAXIMUM_PERIOD_MILLIS = 250L;

    /**
     * Receives the ticks that do not return. The methods are called on the thread of the watch while the tick changes the game, so they must not read
     * the state of the game. A {@link RuntimeException} that they throw is logged.
     */
    public interface Listener {
        /**
         * Called once for a tick that has run for {@value TickWatch#STALL_MILLIS} ms. The default does nothing.
         *
         * @param tick   the tick
         * @param millis the time that the tick has run in milliseconds
         */
        default void onTickStalled(int tick, long millis) {
        }

        /**
         * Called once for a tick that did not end after the watch requested it. The default does nothing.
         *
         * @param tick   the tick
         * @param millis the time that the tick has run in milliseconds
         */
        default void onStopIgnored(int tick, long millis) {
        }
    }

    /**
     * Stores the runner of the shown game's ticks for the thread of the watch.
     */
    private final class StageListener implements GameStageListener {
        /**
         * Called when a game was shown, before the first update of its pacer.
         *
         * @param session the session of the game
         * @param pacer   the pacer that runs the game's ticks
         */
        @Override
        public void onShown(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
            this.watch(session);
        }

        /**
         * Called when the shown game continues with another session, pacer or simulation: after {@link GameStage#show} of the same game
         * ({@link GameSession#isSameGame}) and after a replay restarted its simulation.
         *
         * @param session the current session of the game
         * @param pacer   the current pacer of the game's ticks
         */
        @Override
        public void onSessionChanged(@NotNull GameSession session, @NotNull SimulationPacer pacer) {
            this.watch(session);
        }

        /**
         * Called after the shown game was removed from the stage ({@link GameStage#leave}). Its session is still open, and
         * {@link GameStage#findSession} returns {@code null}.
         */
        @Override
        public void onLeft() {
            TickWatch.this.shownRunner = null;
        }

        private void watch(@NotNull GameSession session) {
            TickWatch.this.tickThread  = Thread.currentThread();
            TickWatch.this.shownRunner = session.getGame().getTickRunner();
        }
    }

    private final @NotNull LongSupplier timeLimit;
    private final @NotNull LongSupplier nanoClock;
    private final @NotNull List<@NotNull Listener> listeners;

    private @Nullable ServiceThread thread;

    /**
     * The thread of the stage, which runs the ticks. Written before {@link #shownRunner}.
     */
    private volatile @Nullable Thread tickThread;
    /**
     * The runner of the shown game's ticks, or {@code null} while no game is shown.
     */
    private volatile @Nullable TickRunner shownRunner;

    /**
     * The runner of the watched tick, or {@code null} while no tick is watched. This field and the following ones are used on the thread of the watch
     * only.
     */
    private @Nullable TickRunner tickRunner;
    private int tick;
    private long startNanos;
    private boolean stallReported;
    private boolean stopRequested;
    private long requestMillis;
    private boolean ignoredReported;

    /**
     * Creates a {@link TickWatch} instance that is not started and adds its listener to the stage.
     *
     * @param stage     the stage that shows the games
     * @param timeLimit returns the time limit of the ticks that run now in milliseconds, or {@link SimulationAdvance#NO_TIME_LIMIT}; called on the thread of the watch
     */
    public TickWatch(@NotNull GameStage stage, @NotNull LongSupplier timeLimit) {
        this(stage, timeLimit, System::nanoTime);
    }

    /**
     * Creates a {@link TickWatch} instance that is not started and reads another clock, and adds its listener to the stage.
     *
     * @param stage     the stage that shows the games
     * @param timeLimit returns the time limit of the ticks that run now in milliseconds, or {@link SimulationAdvance#NO_TIME_LIMIT}; called on the thread of the watch
     * @param nanoClock the clock in nanoseconds
     */
    TickWatch(@NotNull GameStage stage, @NotNull LongSupplier timeLimit, @NotNull LongSupplier nanoClock) {
        this.timeLimit = timeLimit;
        this.nanoClock = nanoClock;
        this.listeners = new CopyOnWriteArrayList<>();

        this.thread = null;

        this.tickThread  = null;
        this.shownRunner = null;

        this.tickRunner      = null;
        this.tick            = TickRunner.NO_RUNNING_TICK;
        this.startNanos      = 0L;
        this.stallReported   = false;
        this.stopRequested   = false;
        this.requestMillis   = 0L;
        this.ignoredReported = false;

        stage.addListener(new StageListener());
    }


    /**
     * Adds a listener after the others. Can be called on any thread.
     *
     * @param listener the listener
     */
    public void addListener(@NotNull Listener listener) {
        this.listeners.add(listener);
    }

    /**
     * Removes a listener. Does nothing if it was not added. Can be called on any thread; a call of the listener that already began can still run.
     *
     * @param listener the listener
     */
    public void removeListener(@NotNull Listener listener) {
        this.listeners.remove(listener);
    }

    /**
     * Starts the thread of the watch.
     *
     * @param work the scope of the thread
     * @throws IllegalStateException if the watch is started or the scope is closed
     */
    public void start(@NotNull WorkScope work) {
        if (this.thread != null) {
            throw Exceptions.newIllegalStateException("The tick watch is already started.");
        }

        this.thread = work.startLoop(ThreadSpec.named(THREAD_NAME), Duration.ZERO, () -> Thread.sleep(this.check()));
    }

    /**
     * Reads the running tick once, and reports it or requests its end if its time elapsed.
     *
     * @return the time until the next check in milliseconds
     */
    long check() {
        long limit = this.timeLimit.getAsLong();
        TickRunner runner = this.shownRunner;
        int running = runner != null ? runner.getRunningTick() : TickRunner.NO_RUNNING_TICK;

        if (runner == null || running == TickRunner.NO_RUNNING_TICK) {
            this.tickRunner = null;
        } else if (runner != this.tickRunner || running != this.tick || this.stopRequested && !runner.isStopRequested()) {
            this.tickRunner      = runner;
            this.tick            = running;
            this.startNanos      = this.nanoClock.getAsLong();
            this.stallReported   = false;
            this.stopRequested   = false;
            this.ignoredReported = false;
        } else if (!runner.isStopRefused()) {
            this.checkTick(runner, limit);
        }

        return limit == SimulationAdvance.NO_TIME_LIMIT
               ? MAXIMUM_PERIOD_MILLIS
               : Math.clamp(limit / CHECKS_PER_LIMIT, MINIMUM_PERIOD_MILLIS, MAXIMUM_PERIOD_MILLIS);
    }

    /**
     * Stops the thread of the watch. Does nothing if it was not started.
     */
    @Override
    public void close() {
        ServiceThread started = this.thread;

        if (started != null) {
            started.stop();
        }

        this.thread = null;
    }

    private void checkTick(@NotNull TickRunner runner, long limit) {
        long elapsed = TimeUnit.NANOSECONDS.toMillis(this.nanoClock.getAsLong() - this.startNanos);

        if (limit != SimulationAdvance.NO_TIME_LIMIT && elapsed >= limit) {
            this.requestStop(runner, elapsed, limit);
        }

        if (!this.stallReported && elapsed >= STALL_MILLIS) {
            this.stallReported = true;

            this.logStall(elapsed);
            this.callListeners(listener -> listener.onTickStalled(this.tick, elapsed));
        }
    }

    private void requestStop(@NotNull TickRunner runner, long elapsed, long limit) {
        if (!this.stopRequested) {
            this.stopRequested = runner.requestStop(this.tick, limit);
            this.requestMillis = elapsed;

            return;
        }

        if (!this.ignoredReported && elapsed - this.requestMillis >= limit) {
            this.ignoredReported = true;

            LOGGER.warning("TICK WATCH: tick {0} has run {1} ms and did not end after the request.", this.tick, elapsed);

            this.callListeners(listener -> listener.onStopIgnored(this.tick, elapsed));
        }
    }

    private void logStall(long elapsed) {
        Thread stalled = this.tickThread;
        StringBuilder stack = new StringBuilder();

        if (stalled == null) {
            return;
        }

        for (StackTraceElement element : stalled.getStackTrace()) {
            stack.append(System.lineSeparator()).append("    at ").append(element);
        }

        LOGGER.warning("SIM STALL: tick {0} has run {1} ms on thread {2}{3}", this.tick, elapsed, stalled.getName(), stack);
    }

    private void callListeners(@NotNull Consumer<@NotNull Listener> call) {
        for (Listener listener : this.listeners) {
            try {
                call.accept(listener);
            } catch (RuntimeException exception) {
                LOGGER.warning("TICK WATCH: a listener failed: {0}", exception);
            }
        }
    }
}
