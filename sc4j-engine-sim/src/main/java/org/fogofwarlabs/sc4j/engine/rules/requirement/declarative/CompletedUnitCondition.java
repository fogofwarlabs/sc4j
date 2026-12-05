package org.fogofwarlabs.sc4j.engine.rules.requirement.declarative;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.rules.requirement.*;
import org.jetbrains.annotations.NotNull;

/**
 * Requires the player to own a number of completed units of a unit type, as the player table of the unit types counts them
 * ({@link PlayerProperties#COMPLETED_UNIT_COUNT}). A failed test returns the condition's own {@link MissingUnitResult}, which names the unit type.
 */
public final class CompletedUnitCondition implements RequirementCondition {
    private final @NotNull UnitType unitType;
    private final int count;
    private final @NotNull MissingUnitResult missing;

    /**
     * Creates a {@link CompletedUnitCondition} instance that requires one completed unit.
     *
     * @param unitType the unit type
     */
    public CompletedUnitCondition(@NotNull UnitType unitType) {
        this(unitType, 1);
    }

    /**
     * Creates a {@link CompletedUnitCondition} instance.
     *
     * @param unitType the unit type
     * @param count    the number of completed units required, at least {@code 1}
     * @throws IllegalArgumentException if the count is below {@code 1}
     */
    public CompletedUnitCondition(@NotNull UnitType unitType, int count) {
        if (count < 1) {
            throw Exceptions.newIllegalArgumentException("Invalid required unit count: {0}", count);
        }

        this.unitType = unitType;
        this.count    = count;
        this.missing  = new MissingUnitResult(unitType, count);
    }

    /**
     * Tests this condition.
     *
     * @param context the check: the action, the type, the player, the acting unit and the game content
     * @return {@link StandardRequirementResult#MET} if the player owns enough completed units, otherwise the condition's {@link MissingUnitResult}
     */
    @Override
    public @NotNull RequirementResult test(@NotNull RequirementContext context) {
        int completed = context.getContent().getPlayerTable(UnitType.KIND)
                               .get(PlayerProperties.COMPLETED_UNIT_COUNT, context.getPlayer(), this.unitType);

        return completed >= this.count ? StandardRequirementResult.MET : this.missing;
    }
}
