package org.fogofwarlabs.sc4j.engine.rules.requirement.declarative;

import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.type.UpgradeType;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementCondition;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementContext;
import org.fogofwarlabs.sc4j.engine.rules.requirement.RequirementResult;
import org.fogofwarlabs.sc4j.engine.rules.requirement.StandardRequirementResult;
import org.jetbrains.annotations.NotNull;

/**
 * Requires the player to have at least a level of an upgrade.
 */
public final class UpgradeLevelCondition implements RequirementCondition {
    private final @NotNull UpgradeType upgrade;
    private final int level;

    /**
     * Creates an {@link UpgradeLevelCondition} instance.
     *
     * @param upgrade the upgrade
     * @param level   the lowest accepted level
     */
    public UpgradeLevelCondition(@NotNull UpgradeType upgrade, int level) {
        this.upgrade = upgrade;
        this.level   = level;
    }

    /**
     * Tests this condition.
     *
     * @param context the check: the action, the type, the player, the acting unit and the game content
     * @return {@link StandardRequirementResult#MET} if the player has the level, otherwise {@link StandardRequirementResult#MISSING_UPGRADE_LEVEL}
     */
    @Override
    public @NotNull RequirementResult test(@NotNull RequirementContext context) {
        return context.getContent().getPlayerTable(UpgradeType.KIND)
                      .get(PlayerProperties.UPGRADE_LEVEL, context.getPlayer(), this.upgrade) >= this.level
               ? StandardRequirementResult.MET
               : StandardRequirementResult.MISSING_UPGRADE_LEVEL;
    }
}
