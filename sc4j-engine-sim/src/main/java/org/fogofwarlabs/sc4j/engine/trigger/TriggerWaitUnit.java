package org.fogofwarlabs.sc4j.engine.trigger;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Declares the wait unit of a game's triggers: converts the ticks between two updates of the standard trigger system into the time its waits
 * count down by ({@link StandardTriggerSystem.Builder#setWaitUnit}, {@link TriggerContext#getWaitCountdown()}). The engine default is
 * {@link #TICKS}; a game whose waits count another unit, such as milliseconds of game time at a game speed the game keeps, returns the time of
 * the ticks in that unit, so its wait actions and running triggers hold their waits in its unit and nothing converts them.
 * <p>
 * Determinism contract: the time depends only on the game state and the ticks.
 */
@FunctionalInterface
public interface TriggerWaitUnit {
    /**
     * Waits in ticks: the time of a number of ticks is that number.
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
