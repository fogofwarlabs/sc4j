package org.fogofwarlabs.sc4j.engine.rules.requirement.declarative;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.type.TechType;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementCondition;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementContext;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementResult;
import org.fogofwarlabs.sc4j.engine.rules.requirement.StandardRequirementResult;
import org.jetbrains.annotations.NotNull;

/**
 * Requires the player to have researched a tech.
 */
public final class TechResearchedCondition implements RequirementCondition {
    private final @NotNull TechType tech;

    /**
     * Creates a {@link TechResearchedCondition} instance.
     *
     * @param tech the tech
     */
    public TechResearchedCondition(@NotNull TechType tech) {
        this.tech = tech;
    }

    /**
     * Tests this condition.
     *
     * @param context the check: the action, the type, the player, the acting unit and the game content
     * @return {@link StandardRequirementResult#MET} if the player has researched the tech, otherwise {@link StandardRequirementResult#MISSING_TECH}
     */
    @Override
    public @NotNull RequirementResult test(@NotNull RequirementContext context) {
        return context.getContent().getPlayerTable(TechType.KIND).get(PlayerProperties.TECH_RESEARCHED, context.getPlayer(), this.tech)
               ? StandardRequirementResult.MET
               : StandardRequirementResult.MISSING_TECH;
    }
}
