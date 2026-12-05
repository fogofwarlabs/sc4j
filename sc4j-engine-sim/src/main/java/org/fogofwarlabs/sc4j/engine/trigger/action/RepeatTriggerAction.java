package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.trigger.RunningTrigger;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerAction;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.jetbrains.annotations.NotNull;

/**
 * Makes the running trigger run again each time its conditions hold ({@link RunningTrigger#setRepeating}); it always finishes.
 */
public final class RepeatTriggerAction implements TriggerAction {
    /**
     * The action; it has no fields.
     */
    public static final @NotNull RepeatTriggerAction INSTANCE = new RepeatTriggerAction();

    private RepeatTriggerAction() {
    }


    /**
     * Runs the action for the player whose triggers run.
     * <p>
     * Makes the running trigger repeat.
     *
     * @param context the context of the evaluation
     * @param trigger the running trigger
     * @return {@code true}: the action finishes
     */
    @Override
    public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
        trigger.setRepeating(true);

        return true;
    }
}
