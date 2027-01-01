package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.trigger.RunningTrigger;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerAction;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerUnitFilter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Does something to each unit a filter names ({@link #apply}), in pool order, up to a limit. A mod extends it for an action on units of its
 * own.
 * <p>
 * The walk reads the filter's region once and tests each unit when it comes to it. The action may take units out of the game; the units that were
 * inside the unit are then passed over. It counts no more units than the filter names when the walk starts, also if units come into the game
 * meanwhile. It does nothing when the filter's player selector names no player of the game, and always finishes.
 */
public abstract class UnitAction implements TriggerAction {
    /**
     * The limit of an action on every unit the filter names.
     */
    public static final int ALL_UNITS = -1;

    /**
     * Finds the next unit in pool order that is not inside a unit.
     */
    private static @Nullable Unit findNextOutside(@NotNull EntityPool<Unit> pool, @NotNull Unit unit) {
        Unit next = pool.findNextUsed(unit);

        while (next != null && isInside(next, unit)) {
            next = pool.findNextUsed(next);
        }

        return next;
    }

    private static boolean isInside(@NotNull Unit unit, @NotNull Unit container) {
        for (Unit holder = unit.findContainer(); holder != null; holder = holder.findContainer()) {
            if (holder == container) {
                return true;
            }
        }

        return false;
    }

    /**
     * Finds the unit the walk goes on with after a unit left the pool: the next one, or without it the one after the last unit passed.
     */
    private static @Nullable Unit findNextAfterRemoval(@NotNull EntityPool<Unit> pool, long next, long passed) {
        Unit nextUnit = pool.resolveEncoded(next);
        Unit passedUnit = pool.resolveEncoded(passed);

        if (nextUnit != null || next == EntityRef.NONE) {
            return nextUnit;
        }

        return passedUnit != null ? pool.findNextUsed(passedUnit) : pool.findFirstUsed();
    }


    private final @NotNull TriggerUnitFilter units;
    private final int limit;

    /**
     * Creates a {@link UnitAction} instance.
     *
     * @param units the units the action works on
     * @param limit the largest number of units the action works on, {@link #ALL_UNITS} for all
     */
    protected UnitAction(@NotNull TriggerUnitFilter units, int limit) {
        this.units = units;
        this.limit = limit;
    }

    /**
     * @return the units the action works on
     */
    public final @NotNull TriggerUnitFilter getUnits() {
        return this.units;
    }

    /**
     * @return the largest number of units the action works on, {@link #ALL_UNITS} for all
     */
    public final int getLimit() {
        return this.limit;
    }


    /**
     * Runs the action for the player whose triggers run.
     * <p>
     * Applies the action to the units the filter names, up to the limit.
     *
     * @param context the context of the evaluation
     * @param trigger the running trigger
     * @return {@code true}: the action finishes
     */
    @Override
    public final boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
        Game game = context.getGame();
        EntityPool<Unit> pool = game.getPool(Unit.KIND);
        TypeTable<UnitType> table = game.getContent().getTable(UnitType.KIND);
        WorldRegion area = this.units.findCurrentRegion(context);

        int named = this.units.count(context);
        int most = this.limit == ALL_UNITS ? named : Math.min(this.limit, named);
        int applied = 0;
        long passed = EntityRef.NONE;
        Unit unit = pool.findFirstUsed();

        while (unit != null && applied < most) {
            long current = pool.encodeRef(unit);

            if (!this.units.matches(context, table, area, unit)) {
                passed = current;
                unit   = pool.findNextUsed(unit);

                continue;
            }

            long next = pool.encodeRef(findNextOutside(pool, unit));

            if (this.apply(context, unit)) {
                applied++;
            }

            if (pool.resolveEncoded(current) != null) {
                passed = current;
                unit   = pool.findNextUsed(unit);
            } else {
                unit = findNextAfterRemoval(pool, next, passed);
            }
        }

        return true;
    }

    /**
     * Applies the action to one unit the filter names.
     *
     * @param context the context of the evaluation
     * @param unit    the unit, in the game
     * @return {@code true} if the unit counts towards the limit, {@code false} if the action left it as it was
     */
    protected abstract boolean apply(@NotNull TriggerContext context, @NotNull Unit unit);
}
