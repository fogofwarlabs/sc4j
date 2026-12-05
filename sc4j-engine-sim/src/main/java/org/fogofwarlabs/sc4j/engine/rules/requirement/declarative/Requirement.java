package org.fogofwarlabs.sc4j.engine.rules.requirement.declarative;

import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementCondition;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementContext;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementResult;
import org.fogofwarlabs.sc4j.engine.rules.requirement.StandardRequirementResult;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the declarative requirement of one action and type: every condition must be met, tested in the listed order.
 */
public final class Requirement {
    /**
     * Creates a {@link Requirement} instance of all the given conditions.
     *
     * @param conditions the conditions, copied; none makes a requirement that is always met
     * @return the created {@link Requirement} instance
     */
    public static @NotNull Requirement allOf(@NotNull RequirementCondition @NotNull ... conditions) {
        return new Requirement(conditions.clone());
    }

    private final @NotNull RequirementCondition @NotNull [] conditions;

    private Requirement(@NotNull RequirementCondition @NotNull [] conditions) {
        this.conditions = conditions;
    }

    /**
     * Tests the conditions in order and stops at the first failure.
     *
     * @param context the check: the action, the type, the player, the acting unit and the game content
     * @return {@link StandardRequirementResult#MET}, or the first failure
     */
    public @NotNull RequirementResult test(@NotNull RequirementContext context) {
        for (RequirementCondition condition : this.conditions) {
            RequirementResult result = condition.test(context);

            if (!result.isMet()) {
                return result;
            }
        }

        return StandardRequirementResult.MET;
    }
}
