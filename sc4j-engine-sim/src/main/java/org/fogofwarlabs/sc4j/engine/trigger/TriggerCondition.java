package org.fogofwarlabs.sc4j.engine.trigger;

import org.jetbrains.annotations.NotNull;

/**
 * Tests one condition of a trigger: an object that holds its own typed fields, such as the player, the unit type, the region, the comparison and
 * the amount of a unit count ({@link org.fogofwarlabs.sc4j.engine.trigger.condition.UnitCountCondition}). The engine conditions are in
 * {@code engine.trigger.condition}; a game adds its own by implementing this interface, and its map format builds them by name.
 * <p>
 * A condition is immutable and shared by every game of its map, and it does not change the game. It runs for every tested condition of every
 * evaluated trigger, so it allocates nothing per call.
 */
@FunctionalInterface
public interface TriggerCondition {
    /**
     * Tests the condition for the player whose triggers run.
     *
     * @param context the context of the evaluation
     * @return {@code true} if the condition holds, {@code false} otherwise
     */
    boolean test(@NotNull TriggerContext context);
}
