package org.fogofwarlabs.sc4j.engine.trigger.condition;

import org.fogofwarlabs.sc4j.engine.trigger.TriggerCondition;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.jetbrains.annotations.NotNull;

/**
 * Holds or does not hold, whatever the game: the condition of a trigger that runs at once ({@link #ALWAYS}) or never ({@link #NEVER}).
 */
public final class ConstantCondition implements TriggerCondition {
    /**
     * The condition that always holds.
     */
    public static final @NotNull ConstantCondition ALWAYS = new ConstantCondition(true);
    /**
     * The condition that never holds.
     */
    public static final @NotNull ConstantCondition NEVER = new ConstantCondition(false);

    private final boolean value;

    private ConstantCondition(boolean value) {
        this.value = value;
    }


    /**
     * Tests the condition for the player whose triggers run.
     * <p>
     * Holds for {@link #ALWAYS} and not for {@link #NEVER}.
     *
     * @param context the context of the evaluation
     * @return {@code true} if the condition holds, {@code false} otherwise
     */
    @Override
    public boolean test(@NotNull TriggerContext context) {
        return this.value;
    }
}
