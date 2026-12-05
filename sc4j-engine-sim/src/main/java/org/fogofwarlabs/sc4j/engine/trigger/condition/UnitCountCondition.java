package org.fogofwarlabs.sc4j.engine.trigger.condition;

import org.fogofwarlabs.sc4j.engine.trigger.Comparison;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerCondition;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerUnitFilter;
import org.jetbrains.annotations.NotNull;

/**
 * Holds when the number of a player's units of a unit type and tag (any if absent) in a region (the whole map if absent) compares with an
 * amount ({@link TriggerUnitFilter#count}). With a region and {@link Comparison#AT_LEAST} it tells whether a player brought units into the region.
 * It does not hold when the player selector names no player of the game.
 */
public final class UnitCountCondition implements TriggerCondition {
    private final @NotNull TriggerUnitFilter units;
    private final @NotNull Comparison comparison;
    private final int amount;

    /**
     * Creates a {@link UnitCountCondition} instance.
     *
     * @param units      the units counted
     * @param comparison how the count compares with the amount
     * @param amount     the amount
     */
    public UnitCountCondition(@NotNull TriggerUnitFilter units, @NotNull Comparison comparison, int amount) {
        this.units      = units;
        this.comparison = comparison;
        this.amount     = amount;
    }

    /**
     * @return the units counted
     */
    public @NotNull TriggerUnitFilter getUnits() {
        return this.units;
    }

    /**
     * @return how the count compares with the amount
     */
    public @NotNull Comparison getComparison() {
        return this.comparison;
    }

    /**
     * @return the amount the count is compared with
     */
    public int getAmount() {
        return this.amount;
    }


    /**
     * Tests the condition for the player whose triggers run.
     * <p>
     * Counts the units and compares the count with the amount.
     *
     * @param context the context of the evaluation
     * @return {@code true} if the condition holds, {@code false} otherwise
     */
    @Override
    public boolean test(@NotNull TriggerContext context) {
        int count = this.units.count(context);

        return count >= 0 && this.comparison.test(count, this.amount);
    }
}
