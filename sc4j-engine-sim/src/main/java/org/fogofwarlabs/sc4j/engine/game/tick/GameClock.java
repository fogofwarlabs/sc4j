package org.fogofwarlabs.sc4j.engine.game.tick;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Counts the ticks of a game and holds whether it is paused and how long its ticks take.
 * <p>
 * Two counters:
 * <ul>
 *     <li>{@link #getTick()} counts every tick, paused ticks included. Between ticks it is the number of the next tick, {@code 0} before the first;
 *     during a tick it is the number of the running tick.</li>
 *     <li>{@link #getGameTime()} counts the ticks that advanced the game. Between ticks it is the number of advanced ticks; during an advancing tick
 *     it includes the running one, {@code 1} for the first.</li>
 * </ul>
 * The tick rate ({@link #getTickRate()}) is the duration of one tick at the game's current speed: the nominal one of the game's definition
 * ({@link org.fogofwarlabs.sc4j.engine.game.GameDefinition#getTickRate()}) until a command or a phase sets another, which takes effect at the next
 * tick. Both counters, the paused flag and the tick rate are part of the state hash and the state snapshot.
 * <p>
 * A driver may hold one tick paused from outside the game ({@link #holdTick()}): the held tick runs as a paused tick and the game's own paused flag
 * stays as it is. The hold lasts until the end of the tick and is neither hashed nor snapshotted.
 * <p>
 * {@link #getBoundaryCount()} tells a running tick from the pause before or after it, for a system that keeps an answer for the length of a tick.
 */
public final class GameClock implements StateHashContributor, SnapshotContributor {
    private int tick;
    private int gameTime;
    private boolean paused;
    private @NotNull TickRate tickRate;

    private boolean held;

    private long boundaryCount;

    /**
     * Creates a {@link GameClock} instance before the first tick, not paused.
     *
     * @param tickRate the duration of one tick at the start, the nominal one of the game's definition
     */
    @ApiStatus.Internal
    public GameClock(@NotNull TickRate tickRate) {
        this.tick     = 0;
        this.gameTime = 0;
        this.paused   = false;
        this.tickRate = tickRate;

        this.held = false;

        this.boundaryCount = 0L;
    }

    /**
     * @return the tick number, paused ticks included: between ticks the number of the next tick, during a tick the number of the running tick
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the game time in ticks: the ticks that advanced the game, including the running one
     */
    public int getGameTime() {
        return this.gameTime;
    }

    /**
     * @return {@code true} if the next ticks do not advance the game, {@code false} otherwise
     */
    public boolean isPaused() {
        return this.paused;
    }

    /**
     * Sets whether the next ticks advance the game. A command or a phase that runs while paused sets it; it takes effect at the next tick.
     *
     * @param paused whether the next ticks do not advance the game
     */
    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    /**
     * @return the duration of one tick at the game's current speed
     */
    public @NotNull TickRate getTickRate() {
        return this.tickRate;
    }

    /**
     * Sets the duration of one tick at the game's speed. A command or a phase sets it; it takes effect at the next tick.
     *
     * @param tickRate the duration of one tick
     */
    public void setTickRate(@NotNull TickRate tickRate) {
        this.tickRate = tickRate;
    }

    /**
     * @return {@code true} if a driver holds the next or running tick paused ({@link #holdTick()}), {@code false} otherwise
     */
    public boolean isHeld() {
        return this.held;
    }

    /**
     * @return {@code true} if the next or running tick does not advance the game: the game is paused or a driver holds the tick, {@code false} otherwise
     */
    public boolean isTickPaused() {
        return this.paused || this.held;
    }

    /**
     * Returns how many starts and ends of ticks and setup ticks the clock passed in this process. Two equal answers were given in the same tick or
     * in the same pause between two ticks. The number is part of neither the state hash nor the snapshot, so only its equality has a meaning.
     *
     * @return the number of passed tick boundaries
     */
    public long getBoundaryCount() {
        return this.boundaryCount;
    }

    /**
     * Holds the next tick paused from outside the game: its inputs still hand over their commands, only the phases that run while paused run and
     * the game time does not advance; the game's own paused flag is not changed. Called between ticks, before the tick runs (in
     * {@link org.fogofwarlabs.sc4j.engine.simulation.TickInputs#prepare}); the hold ends with the tick.
     */
    public void holdTick() {
        this.held = true;
    }


    /**
     * Counts the start or the end of a tick or of a setup tick.
     */
    void passBoundary() {
        this.boundaryCount++;
    }

    /**
     * Advances the game time at the start of a tick that advances the game.
     */
    void advanceGameTime() {
        this.gameTime++;
    }

    /**
     * Advances the tick number at the end of a tick.
     */
    void endTick() {
        this.held = false;
        this.tick++;
    }

    /**
     * Mixes this part of the simulation state into the hash: the tick number, the game time, the paused flag and the tick rate's period
     * ({@link TickRate#getPeriodMicroseconds()}, {@link TickRate#getPeriodTicks()}).
     *
     * @param hash  the hash being computed
     * @param scope the scope of the pass, {@link StateScope#SHARED} for the shared state hash or {@link StateScope#MACHINE} for the full one
     */
    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
        hash.mix(this.tick);
        hash.mix(this.gameTime);
        hash.mixBoolean(this.paused);
        hash.mix(this.tickRate.getPeriodMicroseconds());
        hash.mix(this.tickRate.getPeriodTicks());
    }

    /**
     * Tests whether this part can write its state concurrently with the other parts of its game that answer {@code true}
     * ({@link org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotBuffer#capture}). Such a part's {@link #writeSnapshot} only reads, or changes
     * only state that no other part's {@link #writeSnapshot}, {@link StateHashContributor#contributeStateHash} or getter reads, and writes the same
     * values on any thread. It never runs while the game runs a tick or while the same part writes its state for another capture. A part made of
     * other contributors answers for them too ({@link SnapshotContributor#isConcurrentCaptureReady}). A part that answers {@code false} is written
     * alone, after every part before it and before every part after it, as a single writer writes it.
     * <p>
     * Writing reads only this part's own state.
     *
     * @return {@code true}
     */
    @Override
    public boolean canCaptureConcurrently() {
        return true;
    }

    /**
     * Writes this part of the simulation state: the tick number, the game time, the paused flag and the tick rate's period.
     *
     * @param writer the writer of the snapshot
     */
    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
        writer.writeInt(this.tick);
        writer.writeInt(this.gameTime);
        writer.writeBoolean(this.paused);
        writer.writeInt(this.tickRate.getPeriodMicroseconds());
        writer.writeInt(this.tickRate.getPeriodTicks());
    }

    /**
     * Reads this part of the simulation state back, replacing the current values; a hold of the next tick ends.
     *
     * @param reader the reader of the snapshot
     * @throws IOException if the snapshot ends early or its tick rate's period is no valid one ({@link TickRate#ofPeriod})
     */
    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) throws IOException {
        this.tick     = reader.readInt();
        this.gameTime = reader.readInt();
        this.paused   = reader.readBoolean();

        int periodMicroseconds = reader.readInt();
        int periodTicks = reader.readInt();

        if (periodMicroseconds != this.tickRate.getPeriodMicroseconds() || periodTicks != this.tickRate.getPeriodTicks()) {
            try {
                this.tickRate = TickRate.ofPeriod(periodMicroseconds, periodTicks);
            } catch (IllegalArgumentException exception) {
                throw Exceptions.newIOException(exception, "Invalid tick period in the snapshot: {0} us for {1} ticks", periodMicroseconds, periodTicks);
            }
        }

        this.held = false;
    }
}
