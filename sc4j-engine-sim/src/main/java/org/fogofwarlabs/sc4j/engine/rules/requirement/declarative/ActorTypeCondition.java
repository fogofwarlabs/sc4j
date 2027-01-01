package org.fogofwarlabs.sc4j.engine.rules.requirement.declarative;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementCondition;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementContext;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementResult;
import org.fogofwarlabs.sc4j.engine.rules.requirement.StandardRequirementResult;
import org.jetbrains.annotations.NotNull;

/**
 * Requires the acting unit to be of one of the listed unit types: the producers of a unit, the researchers of an upgrade.
 */
public final class ActorTypeCondition implements RequirementCondition {
    private final @NotNull UnitType @NotNull [] actorTypes;

    /**
     * Creates an {@link ActorTypeCondition} instance.
     *
     * @param actorTypes the unit types that may act, copied
     */
    public ActorTypeCondition(@NotNull UnitType @NotNull ... actorTypes) {
        this.actorTypes = actorTypes.clone();
    }

    /**
     * Tests this condition.
     *
     * @param context the check: the action, the type, the player, the acting unit and the game content
     * @return {@link StandardRequirementResult#MET} if the actor is of a listed type, otherwise {@link StandardRequirementResult#WRONG_ACTOR}
     */
    @Override
    public @NotNull RequirementResult test(@NotNull RequirementContext context) {
        UnitType actorType = context.findActorType();

        for (UnitType allowed : this.actorTypes) {
            if (allowed == actorType) {
                return StandardRequirementResult.MET;
            }
        }

        return StandardRequirementResult.WRONG_ACTOR;
    }
}
