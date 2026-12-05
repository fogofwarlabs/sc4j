package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.trigger.*;
import org.jetbrains.annotations.NotNull;

/**
 * Gives units to another player: the units a filter names, in pool order, at most a number of them ({@link RemoveUnitsAction#ALL_UNITS} for
 * all), each through the unit lifecycle ({@link UnitLifecycle#transfer}). It does nothing when a player selector names no player of the game, and
 * always finishes.
 */
public final class GiveUnitsAction implements TriggerAction {
    private final @NotNull TriggerUnitFilter units;
    private final @NotNull PlayerSelector targetPlayer;
    private final int limit;

    /**
     * Creates a {@link GiveUnitsAction} instance.
     *
     * @param units        the units given
     * @param targetPlayer the player the units are given to
     * @param limit        the largest number of units given, {@link RemoveUnitsAction#ALL_UNITS} for all
     */
    public GiveUnitsAction(@NotNull TriggerUnitFilter units, @NotNull PlayerSelector targetPlayer, int limit) {
        this.units        = units;
        this.targetPlayer = targetPlayer;
        this.limit        = limit;
    }

    /**
     * @return the units given
     */
    public @NotNull TriggerUnitFilter getUnits() {
        return this.units;
    }

    /**
     * @return the player the units are given to
     */
    public @NotNull PlayerSelector getTargetPlayer() {
        return this.targetPlayer;
    }

    /**
     * @return the largest number of units given, {@link RemoveUnitsAction#ALL_UNITS} for all
     */
    public int getLimit() {
        return this.limit;
    }


    /**
     * Runs the action for the player whose triggers run.
     * <p>
     * Gives the units as the class description says.
     *
     * @param context the context of the evaluation
     * @param trigger the running trigger
     * @return {@code true}: the action finishes
     */
    @Override
    public boolean execute(@NotNull TriggerContext context, @NotNull RunningTrigger trigger) {
        Player owner = this.units.getPlayer().resolve(context);
        Player receiver = this.targetPlayer.resolve(context);

        if (owner == null || receiver == null) {
            return true;
        }

        Game game = context.getGame();
        EntityPool<Unit> pool = game.getPool(Unit.KIND);
        TypeTable<UnitType> table = game.getContent().getTable(UnitType.KIND);
        WorldRegion area = this.units.findCurrentRegion(context);

        int given = 0;
        Unit unit = pool.getFirstUsed();

        while (unit != null && (this.limit == RemoveUnitsAction.ALL_UNITS || given < this.limit)) {
            Unit next = pool.getNextUsed(unit);

            if (this.units.matches(table, owner, area, unit)) {
                game.getUnitLifecycle().transfer(unit, receiver);

                given++;
            }

            unit = next;
        }

        return true;
    }
}
