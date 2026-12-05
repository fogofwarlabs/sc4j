package org.fogofwarlabs.sc4j.engine.trigger.condition;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.trigger.Comparison;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerCondition;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerTimers;
import org.jetbrains.annotations.NotNull;

/**
 * Holds when the time that advanced the game compares with a time, both in the time unit of the trigger system: the elapsed time of the timers of
 * the context ({@link TriggerTimers#getElapsedTime}), or the game time in ticks
 * ({@link org.fogofwarlabs.sc4j.engine.game.tick.GameClock#getGameTime()}) for a context without timers.
 */
public final class ElapsedTimeCondition implements TriggerCondition {
    private final @NotNull Comparison comparison;
    private final int time;

    /**
     * Creates an {@link ElapsedTimeCondition} instance.
     *
     * @param comparison how the elapsed time compares with the time
     * @param time       the time, in the time unit of the trigger system
     */
    public ElapsedTimeCondition(@NotNull Comparison comparison, int time) {
        this.comparison = comparison;
        this.time       = time;
    }

    /**
     * @return how the elapsed time compares with the time
     */
    public @NotNull Comparison getComparison() {
        return this.comparison;
    }

    /**
     * @return the time the elapsed time is compared with, in the time unit of the trigger system
     */
    public int getTime() {
        return this.time;
    }


    /**
     * Tests the condition for the player whose triggers run.
     * <p>
     * Compares the elapsed time of the game with the time.
     *
     * @param context the context of the evaluation
     * @return {@code true} if the condition holds, {@code false} otherwise
     */
    @Override
    public boolean test(@NotNull TriggerContext context) {
        Game game = context.getGame();
        TriggerTimers timers = context.findTimers();
        int elapsedTime = timers != null ? timers.getElapsedTime(game) : game.getClock().getGameTime();

        return this.comparison.test(elapsedTime, this.time);
    }
}
