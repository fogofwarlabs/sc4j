package org.fogofwarlabs.sc4j.engine.rules.requirement;

import org.jetbrains.annotations.NotNull;

/**
 * Represents one condition of a requirement: the built-in check of an action ({@link RequirementAction#findBaseCondition}) or a condition
 * declared for a type.
 * <p>
 * Determinism contract: a condition is immutable and shared by every game; a test reads only the simulation state its context names, changes nothing,
 * draws no random value and allocates nothing.
 */
@FunctionalInterface
public interface RequirementCondition {
    /**
     * Tests this condition.
     *
     * @param context the check: the action, the type, the player, the acting unit and the game content
     * @return the result, met or the reason of the failure
     */
    @NotNull RequirementResult test(@NotNull RequirementContext context);
}
