package org.fogofwarlabs.sc4j.engine.trigger;

import org.jetbrains.annotations.NotNull;

/**
 * Runs one action of a trigger: an object that holds its own typed fields, such as the player, the unit type, the region and the count of a unit
 * creation ({@link org.fogofwarlabs.sc4j.engine.trigger.action.CreateUnitsAction}). The engine actions are in {@code engine.trigger.action}; a
 * game adds its own by implementing this interface, and its map format builds them by name.
 * <p>
 * The trigger system runs the actions of a trigger whose conditions held in list order. An action that does not finish (a wait, or an effect
 * that cannot happen yet) ends the actions of the trigger for this run; the next run of the trigger resumes at that action, so an action keeps
 * what it needs between the runs in the running trigger. An action is immutable, shared by every game of its map, and allocates nothing per
 * call.
 * <p>
 * Determinism contract: an action changes the game only through its systems, units and tables and the random generator, in the order its code
 * states; what it does depends only on the game, the context and the running trigger.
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
