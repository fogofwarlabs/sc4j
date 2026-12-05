package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Says where the playback of a {@link ReplayPlayer} ends: at a tick known up front ({@link #atTick}), as an engine replay records it, or when
 * the replayed game reaches a state its inputs decide, for a replay that ends after a number of ticks nobody knows before (its inputs reach
 * the end of their stream, the game ended). The player asks before every tick, between ticks.
 * <p>
 * Determinism contract: the answer depends only on the game in its state between ticks and on the inputs' command stream.
 */
@FunctionalInterface
public interface ReplayEnd {
    /**
     * The end tick of a replay whose end is not known up front.
     */
    int UNKNOWN_TICK = -1;

    /**
     * Creates a {@link ReplayEnd} instance of a replay that ends at a tick known up front: no tick at or after it runs.
     *
     * @param tick the tick the replay ends at, the first tick it does not run, {@code 0} or more
     * @return the created {@link ReplayEnd} instance
     * @throws IllegalArgumentException if the tick is negative
     */
    static @NotNull ReplayEnd atTick(int tick) {
        if (tick < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid replay end tick: {0}", tick);
        }

        return new ReplayEnd() {
            @Override
            public int getTick() {
                return tick;
            }

            @Override
            public boolean isReached(@NotNull Game game, boolean pausedTick) {
                return game.getClock().getTick() >= tick;
            }
        };
    }

    /**
     * @return the tick the replay ends at if it is known up front, {@link #UNKNOWN_TICK} otherwise
     * @implSpec Returns {@link #UNKNOWN_TICK}.
     */
    default int getTick() {
        return UNKNOWN_TICK;
    }

    /**
     * Tests whether the replay ended before its next tick: then the player runs no further tick of that kind.
     *
     * @param game       the replayed game, between ticks
     * @param pausedTick whether the next tick runs held paused ({@link ReplayPlayer.PauseMode#PAUSED_TICKS}); an end may let paused ticks
     *                   run on, so that inputs that act while paused (a viewer's controls) still run after the last recorded tick
     * @return {@code true} if the next tick does not run, {@code false} otherwise
     */
    boolean isReached(@NotNull Game game, boolean pausedTick);
}
