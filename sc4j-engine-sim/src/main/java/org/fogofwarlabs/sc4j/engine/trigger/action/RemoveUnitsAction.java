package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lifecycle.RemovalCause;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.trigger.RunningTrigger;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerAction;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerUnitFilter;
import org.jetbrains.annotations.NotNull;

/**
 * Takes units out of the game: the units a filter names, in pool order, at most a number of them ({@link #ALL_UNITS} for all), each removed
 * through the unit lifecycle with {@link RemovalCause#REMOVED} ({@link UnitLifecycle#remove}). It does nothing when the filter's player selector
 * names no player of the game, and always finishes.
 */
public final class RemoveUnitsAction implements TriggerAction {
    /**
     * The limit that removes every unit the filter names.
     */
    public static final int ALL_UNITS = -1;

    private final @NotNull TriggerUnitFilter units;
    private final int limit;

    /**
     * Creates a {@link RemoveUnitsAction} instance.
     *
     * @param units the units removed
     * @param limit the largest number of units removed, {@link #ALL_UNITS} for all
     */
    public RemoveUnitsAction(@NotNull TriggerUnitFilter units, int limit) {
        this.units = units;
        this.limit = limit;
    }

    /**
     * @return the units removed
     */
    public @NotNull TriggerUnitFilter getUnits() {
        return this.units;
    }

    /**
     * @return the largest number of units removed, {@link #ALL_UNITS} for all
     */
    public int getLimit() {
        return this.limit;
    }


    /**
     * Runs the action for the player whose triggers run.
     * <p>
     * Removes the units as the class description says.
     *
     * @param context the context of the evaluation
     * @param trigger the running trigger
     * @return {@code true}: the action finishes
     */
    @Override
    public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
        Player owner = this.units.getPlayer().resolve(context);

        if (owner == null) {
            return true;
        }

        Game game = context.getGame();
        EntityPool<Unit> pool = game.getPool(Unit.KIND);
        TypeTable<UnitType> table = game.getContent().getTable(UnitType.KIND);
        WorldRegion area = this.units.findCurrentRegion(context);

        int removed = 0;
        Unit unit = pool.getFirstUsed();

        while (unit != null && (this.limit == ALL_UNITS || removed < this.limit)) {
            Unit next = pool.getNextUsed(unit);

            if (this.units.matches(table, owner, area, unit)) {
                game.getUnitLifecycle().remove(unit, RemovalCause.REMOVED);

                removed++;
            }

            unit = next;
        }

        return true;
    }
}
