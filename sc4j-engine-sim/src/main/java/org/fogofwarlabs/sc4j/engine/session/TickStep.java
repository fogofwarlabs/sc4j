package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Runs one tick of an advance at a time: adds the length of the tick to the client time, in one or several frames, grants the tick to the held
 * pacer in the frame of the last part and checks whether it ran.
 * <p>
 * A granted tick that did not run and was not cancelled is granted again in the next frame without more client time.
 */
final class TickStep {
    /**
     * The client time that remains to be added before the next tick is granted, {@code 0} between ticks.
     */
    private long owedMicroseconds;
    /**
     * Whether the full client time of the next tick was added and the tick did not run yet.
     */
    private boolean due;

    /**
     * The simulation whose tick was granted in this frame and was not counted, or {@code null} for none.
     */
    private @Nullable Simulation granted;
    /**
     * The number of ticks the game ran in {@link #granted} before the granted tick ({@link PacedGame#getPresentTick}).
     */
    private int tickBefore;
    private boolean ran;

    /**
     * Creates a {@link TickStep} instance between two ticks.
     */
    TickStep() {
        this.owedMicroseconds = 0L;
        this.due              = false;

        this.granted    = null;
        this.tickBefore = 0;
        this.ran        = false;
    }

    /**
     * @return {@code true} if a part of the client time of the next tick was added and another part remains, {@code false} otherwise
     */
    boolean isTimeOwed() {
        return this.owedMicroseconds > 0L;
    }

    /**
     * @return {@code true} if a tick ran in this frame ({@link #countRun}), {@code false} otherwise
     */
    boolean isRun() {
        return this.ran;
    }

    /**
     * Checks after an update of the scene whether the tick granted in this frame did not run and the game did not advance otherwise. A game whose
     * simulation was replaced since the grant has its own tick count and is not blocked.
     *
     * @param game the game
     * @return {@code true} if the tick did not run, {@code false} otherwise
     */
    boolean isBlocked(@NotNull PacedGame game) {
        Simulation simulation = this.granted;

        return simulation != null && simulation == game.getSession().getSimulation() &&
               game.getPresentTick(simulation) == this.tickBefore && !game.isSeeking();
    }


    /**
     * Begins a frame, in which no tick is granted and none ran yet.
     */
    void beginFrame() {
        this.granted = null;
        this.ran     = false;
    }

    /**
     * Adds the next part of the client time of the next tick and grants the tick if its full time was added.
     *
     * @param game                the game, whose pacer is held
     * @param clock               the held client time
     * @param maximumMicroseconds the maximum client time to add, in microseconds
     */
    void advance(@NotNull PacedGame game, @NotNull ClientClock clock, long maximumMicroseconds) {
        SimulationPacer pacer = game.getPacer();

        if (!this.due) {
            if (this.owedMicroseconds == 0L) {
                UntimedTicks untimed = pacer.findUntimedTicks();

                this.owedMicroseconds = untimed != null && untimed.isNextTickUntimed()
                                        ? untimed.getClientMicroseconds()
                                        : pacer.getNextTickMicroseconds();
            }

            long part = Math.min(this.owedMicroseconds, maximumMicroseconds);

            clock.advance(part);

            this.owedMicroseconds -= part;
            this.due = this.owedMicroseconds == 0L;
        }

        if (this.due) {
            Simulation simulation = game.getSession().getSimulation();

            this.granted    = simulation;
            this.tickBefore = game.getPresentTick(simulation);

            pacer.grantTick();
        }
    }

    /**
     * Checks whether the granted tick ran: the pacer was updated and the number of ticks the game ran increased. A tick counts once.
     *
     * @param game the game, with the pacer to which the tick was granted
     * @return {@code true} if the tick ran and was not counted before, {@code false} otherwise
     */
    boolean countRun(@NotNull PacedGame game) {
        Simulation simulation = this.granted;

        if (simulation == null || game.getPacer().isTickGranted() || game.getPresentTick(simulation) <= this.tickBefore) {
            return false;
        }

        this.due     = false;
        this.granted = null;
        this.ran     = true;

        return true;
    }

    /**
     * Drops the grant of this frame, so that the tick is granted again in the next frame.
     */
    void dropGrant() {
        this.granted = null;
    }

    /**
     * Discards the remaining client time of the next tick and revokes a granted tick for which no update was called. A tick that is running
     * during the call can still be counted.
     *
     * @param pacer the pacer of the game, or {@code null} for none
     */
    void cancel(@Nullable SimulationPacer pacer) {
        this.owedMicroseconds = 0L;
        this.due              = false;

        if (pacer != null && pacer.isTickGranted()) {
            this.granted = null;

            pacer.revokeTick();
        }
    }
}
