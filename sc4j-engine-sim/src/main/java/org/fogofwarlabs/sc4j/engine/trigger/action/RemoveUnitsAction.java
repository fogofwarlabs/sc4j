package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerUnitFilter;
import org.jetbrains.annotations.NotNull;

/**
 * Removes the units a filter names, in pool order, up to a limit, with a cause ({@link UnitLifecycle#remove}): {@link RemovalCause#REMOVED}
 * takes them off the map, {@link RemovalCause#DEATH} kills them without credit. A unit that dies has no hit points left
 * ({@link CombatSystem#setHitPoints}). The units inside a removed unit go with it and do not count towards the limit. It does nothing when the
 * filter's player selector names no player of the game, and always finishes.
 */
public final class RemoveUnitsAction extends UnitAction {
    private final @NotNull RemovalCause cause;

    /**
     * Creates a {@link RemoveUnitsAction} instance.
     *
     * @param units the units removed
     * @param cause why the units leave the game
     * @param limit the largest number of units removed, {@link #ALL_UNITS} for all
     */
    public RemoveUnitsAction(@NotNull TriggerUnitFilter units, @NotNull RemovalCause cause, int limit) {
        super(units, limit);

        this.cause = cause;
    }

    /**
     * @return why the units leave the game
     */
    public @NotNull RemovalCause getCause() {
        return this.cause;
    }


    /**
     * Applies the action to one unit the filter names.
     * <p>
     * Removes the unit.
     *
     * @param context the context of the evaluation
     * @param unit    the unit, in the game
     * @return {@code true}: every unit counts
     */
    @Override
    protected boolean apply(@NotNull TriggerContext context, @NotNull Unit unit) {
        CombatSystem combat = this.cause.isDeath() ? context.getGame().findSystem(CombatSystem.KEY) : null;

        if (combat != null) {
            combat.setHitPoints(unit, 0);
        }

        context.getGame().getUnitLifecycle().remove(unit, this.cause);

        return true;
    }
}
