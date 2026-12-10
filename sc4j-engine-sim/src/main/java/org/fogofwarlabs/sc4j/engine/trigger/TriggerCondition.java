package org.fogofwarlabs.sc4j.engine.trigger;

import org.jetbrains.annotations.NotNull;

/**
 * Tests one condition of a trigger: an object with its own typed fields, such as
 * {@link org.fogofwarlabs.sc4j.engine.trigger.condition.UnitCountCondition}. The engine conditions are in {@code engine.trigger.condition}.
 * <p>
 * A condition is immutable, shared by every game of its map, does not change the game and allocates nothing per call.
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
