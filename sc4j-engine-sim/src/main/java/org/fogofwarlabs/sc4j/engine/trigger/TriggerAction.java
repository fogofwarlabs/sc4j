package org.fogofwarlabs.sc4j.engine.trigger;

import org.jetbrains.annotations.NotNull;

/**
 * Runs one action of a trigger: an object with its own typed fields, such as
 * {@link org.fogofwarlabs.sc4j.engine.trigger.action.CreateUnitsAction}. The engine actions are in {@code engine.trigger.action}.
 * <p>
 * The trigger system runs the actions of a trigger whose conditions held in list order. An action that does not finish ends the actions for
 * this run; the next run resumes at it, and the action keeps its state between runs in the running trigger. An action is immutable, shared by
 * every game of its map, and allocates nothing per call.
 * <p>
 * Determinism contract: an action changes the game only through its systems, units, tables and the random generator, and depends only on the
 * game, the context and the running trigger.
 */
@FunctionalInterface
public interface TriggerAction {
    /**
     * Runs the action for the player whose triggers run.
     *
     * @param context the context of the evaluation
     * @param trigger the running trigger
     * @return {@code true} if the action finished and the next action runs, {@code false} if the trigger waits at this action
     */
    boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger);
}
