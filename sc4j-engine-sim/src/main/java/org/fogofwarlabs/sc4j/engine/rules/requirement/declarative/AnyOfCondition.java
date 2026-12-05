package org.fogofwarlabs.sc4j.engine.rules.requirement.declarative;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementCondition;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementContext;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementResult;
import org.jetbrains.annotations.NotNull;

/**
 * Requires at least one of its alternatives, tested in the listed order.
 */
public final class AnyOfCondition implements RequirementCondition {
    private final @NotNull RequirementCondition @NotNull [] alternatives;

    /**
     * Creates an {@link AnyOfCondition} instance.
     *
     * @param alternatives the alternatives, copied, at least one
     * @throws IllegalArgumentException if no alternative is given
     */
    public AnyOfCondition(@NotNull RequirementCondition @NotNull ... alternatives) {
        if (alternatives.length == 0) {
            throw Exceptions.newIllegalArgumentException("An any-of condition needs at least one alternative.");
        }

        this.alternatives = alternatives.clone();
    }

    /**
     * Tests the alternatives in order until one is met.
     *
     * @param context the check: the action, the type, the player, the acting unit and the game content
     * @return the first met result, or the failure of the first alternative if none is met
     */
    @Override
    public @NotNull RequirementResult test(@NotNull RequirementContext context) {
        RequirementResult firstFailure = this.alternatives[0].test(context);

        if (firstFailure.isMet()) {
            return firstFailure;
        }

        for (int index = 1; index < this.alternatives.length; index++) {
            RequirementResult result = this.alternatives[index].test(context);

            if (result.isMet()) {
                return result;
            }
        }

        return firstFailure;
    }
}
