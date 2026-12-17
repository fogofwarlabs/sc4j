package org.fogofwarlabs.sc4j.engine.rules.requirement;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.jetbrains.annotations.NotNull;

/**
 * Represents the failure of a requirement for completed units: the player lacks completed units of a unit type. A condition returns one shared
 * instance from every failed check.
 */
public final class MissingUnitResult implements RequirementResult {
    private final @NotNull UnitType unitType;
    private final int count;

    /**
     * Creates a {@link MissingUnitResult} instance.
     *
     * @param unitType the unit type the player lacks completed units of
     * @param count    the number of completed units required
     */
    public MissingUnitResult(@NotNull UnitType unitType, int count) {
        this.unitType = unitType;
        this.count    = count;
    }

    /**
     * @return the unit type the player lacks completed units of
     */
    public @NotNull UnitType getUnitType() {
        return this.unitType;
    }

    /**
     * @return the number of completed units required
     */
    public int getCount() {
        return this.count;
    }

    /**
     * @return {@code false}: the requirement is not met
     */
    @Override
    public boolean isMet() {
        return false;
    }
}
