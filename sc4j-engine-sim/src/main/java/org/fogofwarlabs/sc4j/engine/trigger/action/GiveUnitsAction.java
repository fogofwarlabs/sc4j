package org.fogofwarlabs.sc4j.engine.trigger.action;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.lifecycle.UnitLifecycle;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.trigger.PlayerSelector;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerContext;
import org.fogofwarlabs.sc4j.engine.trigger.TriggerUnitFilter;
import org.jetbrains.annotations.NotNull;

/**
 * Gives the units a filter names to another player, in pool order, up to a limit ({@link UnitLifecycle#transfer}). The receiver is the first
 * player the target selector names ({@link PlayerSelector#findFirst}); a unit that is already the receiver's does not count towards the limit.
 * It does nothing when a player selector names no player of the game, and always finishes.
 */
public final class GiveUnitsAction extends UnitAction {
    private final @NotNull PlayerSelector targetPlayer;

    /**
     * Creates a {@link GiveUnitsAction} instance.
     *
     * @param units        the units given
     * @param targetPlayer the player the units are given to
     * @param limit        the largest number of units given, {@link #ALL_UNITS} for all
     */
    public GiveUnitsAction(@NotNull TriggerUnitFilter units, @NotNull PlayerSelector targetPlayer, int limit) {
        super(units, limit);

        this.targetPlayer = targetPlayer;
    }

    /**
     * @return the player the units are given to
     */
    public @NotNull PlayerSelector getTargetPlayer() {
        return this.targetPlayer;
    }


    /**
     * Applies the action to one unit the filter names.
     * <p>
     * Transfers the unit to the receiver.
     *
     * @param context the context of the evaluation
     * @param unit    the unit, in the game
     * @return {@code true} if the unit was given to another player, {@code false} otherwise
     */
    @Override
    protected boolean apply(@NotNull TriggerContext context, @NotNull Unit unit) {
        Player receiver = this.targetPlayer.findFirst(context);

        if (receiver == null || receiver == unit.findOwner()) {
            return false;
        }

        context.getGame().getUnitLifecycle().transfer(unit, receiver);

        return true;
    }
}
