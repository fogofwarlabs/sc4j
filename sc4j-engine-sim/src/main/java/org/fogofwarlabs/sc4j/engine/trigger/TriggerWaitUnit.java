package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Declares the wait unit of a game's triggers: converts the ticks between two updates of {@link StandardTriggerSystem} into the time its waits
 * count down by ({@link StandardTriggerSystem.Builder#setWaitUnit}, {@link TriggerContext#getWaitCountdown()}). The engine default is
 * {@link #TICKS}.
 * <p>
 * Determinism contract: the time depends only on the simulation state and the ticks.
 */
@FunctionalInterface
public interface TriggerWaitUnit {
    /**
     * Waits in ticks.
     */
    @NotNull TriggerWaitUnit TICKS = (game, ticks) -> ticks;

    /**
     * Converts ticks of a game into the time that passes in them, in this unit.
     *
     * @param game  the game whose triggers run
     * @param ticks the ticks, at least {@code 1}
     * @return the time that passes in the ticks, at least {@code 0}
     */
    int convertTicks(@NotNull Game game, int ticks);
}
