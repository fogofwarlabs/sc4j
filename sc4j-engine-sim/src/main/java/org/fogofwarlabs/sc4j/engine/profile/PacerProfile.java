package org.fogofwarlabs.sc4j.engine.profile;

import org.fogofwarlabs.sc4j.engine.session.PacerObserver;
import org.fogofwarlabs.sc4j.engine.session.SimulationPacer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Measures the ticks a {@link SimulationPacer} runs in a {@link Profile} as its observer ({@link SimulationPacer#setObserver}).
 * <p>
 * The {@value #TICKS_SECTION} section times each tick the pacer runs or tries. The {@value #TICKS_RUN_COUNTER} counter counts the ticks that
 * ran. The {@value #BEHIND_COUNTER} counter counts the updates that reached their most ticks with a tick's time still owed. The
 * {@value #WAITING_COUNTER} counter adds the whole milliseconds from a tick that could not run, such as one whose inputs are missing, to the next
 * tick that ran. A wait counts in the frame that ends it and is no part of a frame's time; the time below a whole millisecond carries over to the
 * next wait. Each update also sets the profile's tick budget ({@link Profile#setTickBudget}) to the duration of the next tick.
 */
public final class PacerProfile implements PacerObserver {
    /**
     * The name of the section of the ticks.
     */
    public static final @NotNull String TICKS_SECTION = "ticks";
    /**
     * The name of the counter of the ticks that ran.
     */
    public static final @NotNull String TICKS_RUN_COUNTER = "ticks run";
    /**
     * The name of the counter of the updates that fell behind.
     */
    public static final @NotNull String BEHIND_COUNTER = "behind";
    /**
     * The name of the counter of the milliseconds of the waits for a tick that could not run.
     */
    public static final @NotNull String WAITING_COUNTER = "waiting ms";

    private static final long NOT_WAITING = Long.MIN_VALUE;
    private static final long NANOSECONDS_PER_MILLISECOND = TimeUnit.MILLISECONDS.toNanos(1);

    private final @NotNull Profile profile;

    private final @NotNull ProfileSection ticks;
    private final @NotNull ProfileCounter ticksRun;
    private final @NotNull ProfileCounter behind;
    private final @NotNull ProfileCounter waiting;

    private long waitStart;
    private long waitRemainder;

    /**
     * Creates a {@link PacerProfile} instance and adds its sections and counters to a profile, or takes the ones of the same names.
     *
     * @param profile the profile
     * @param parent  the section the pacer's updates run in, such as the update of a client's frame, or {@code null} for the whole frame
     * @throws IllegalArgumentException if the parent belongs to another profile or a section of the same name lies within another parent
     * @throws IllegalStateException    if the profile cannot hold more sections or counters
     */
    public PacerProfile(@NotNull Profile profile, @Nullable ProfileSection parent) {
        this.profile = profile;

        this.ticks    = profile.addSection(TICKS_SECTION, parent);
        this.ticksRun = profile.addCounter(TICKS_RUN_COUNTER);
        this.behind   = profile.addCounter(BEHIND_COUNTER);
        this.waiting  = profile.addCounter(WAITING_COUNTER);

        this.waitStart     = NOT_WAITING;
        this.waitRemainder = 0L;
    }

    /**
     * @return the profile the ticks are measured in
     */
    public @NotNull Profile getProfile() {
        return this.profile;
    }

    /**
     * @return the section of the ticks, the parent of the sections of a tick's parts
     */
    public @NotNull ProfileSection getTicks() {
        return this.ticks;
    }

    /**
     * @return the counter of the milliseconds of the waits for a tick that could not run
     */
    public @NotNull ProfileCounter getWaiting() {
        return this.waiting;
    }


    /**
     * Runs one tick of the pacer and returns what the tick returned.
     * <p>
     * Runs the tick in the ticks section and counts it if it ran. A tick that could not run starts a wait unless one runs; the next tick that ran
     * ends the wait at its start and adds the wait's whole milliseconds to the waiting counter.
     *
     * @param tick the tick, which returns {@code true} if it ran and {@code false} if it could not run
     * @return what the tick returned
     */
    @Override
    public boolean runTick(@NotNull BooleanSupplier tick) {
        long start = this.waitStart == NOT_WAITING ? NOT_WAITING : this.profile.readClock();
        boolean ran = this.ticks.measure(tick);

        if (!ran) {
            if (this.waitStart == NOT_WAITING) {
                this.waitStart = this.profile.readClock();
            }

            return false;
        }

        this.ticksRun.increment();

        if (this.waitStart != NOT_WAITING) {
            long waited = this.waitRemainder + Math.max(0L, start - this.waitStart);

            this.waiting.add(waited / NANOSECONDS_PER_MILLISECOND);

            this.waitStart     = NOT_WAITING;
            this.waitRemainder = waited % NANOSECONDS_PER_MILLISECOND;
        }

        return true;
    }

    /**
     * Ends an update of the pacer that ran ticks.
     * <p>
     * Counts the update if it fell behind and sets the profile's tick budget.
     *
     * @param fellBehind      whether the update ran its most ticks with a tick's time still owed
     * @param tickNanoseconds the duration of the next tick in nanoseconds
     */
    @Override
    public void endUpdate(boolean fellBehind, long tickNanoseconds) {
        if (fellBehind) {
            this.behind.increment();
        }

        this.profile.setTickBudget(tickNanoseconds);
    }
}
