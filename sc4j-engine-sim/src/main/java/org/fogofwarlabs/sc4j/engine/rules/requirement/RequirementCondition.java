package org.fogofwarlabs.sc4j.engine.rules.requirement;

import org.jetbrains.annotations.NotNull;

/**
 * Represents one condition of a requirement: the built-in check of an action ({@link RequirementAction#getBaseCondition}) or a condition a mod
 * declares for a type. The engine supplies the declarative conditions of {@code requirement.declarative}; a mod implements its own.
 * <p>
 * Determinism contract: a condition is immutable and shared by every game; a test reads only the game state its context names, changes nothing,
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
