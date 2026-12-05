package org.fogofwarlabs.sc4j.engine.trigger;

import org.jetbrains.annotations.NotNull;

/**
 * Holds the conditions and actions of one trigger as its trigger system reads them on every run: a fixed list ({@link Trigger.Builder#addCondition},
 * {@link Trigger.Builder#addAction}) or records the game changes while it runs ({@link Trigger.Builder#setRecords}), such as trigger records in the
 * game's own memory that its memory writes rewrite. The system reads the counts and the entries on every run of the trigger, so a change takes
 * effect at the next condition or action it reads; a trigger that resumes at an action index the records no longer have finishes its actions.
 * <p>
 * Determinism contract: the records depend only on the game state; reading them allocates nothing and draws no random value.
 */
public interface TriggerRecords {
    /**
     * @return the number of conditions
     */
    int getConditionCount();

    /**
     * Returns a condition.
     *
     * @param index the condition index, {@code 0} up to the count minus one
     * @return the condition
     * @throws IndexOutOfBoundsException if the index is out of range
     */
    @NotNull TriggerCondition getCondition(int index);

    /**
     * @return the number of actions
     */
    int getActionCount();

    /**
     * Returns an action.
     *
     * @param index the action index, {@code 0} up to the count minus one
     * @return the action
     * @throws IndexOutOfBoundsException if the index is out of range
     */
    @NotNull TriggerAction getAction(int index);
}
