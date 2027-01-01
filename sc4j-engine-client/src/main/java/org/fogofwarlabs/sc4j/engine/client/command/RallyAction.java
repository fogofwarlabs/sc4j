package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.production.SetRallyPointCommandType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Sets the rally point of the selected producers ({@link #isProducer}) of the local player. The targeted action submits one
 * {@link SetRallyPointCommandType} command per producer, on the target unit for a unit target, else on the target's point. The action is refused
 * while no selected producer may have a rally point ({@link PlayerActions#checkRallyPoint}).
 */
public final class RallyAction implements CommandAction {
    private final @NotNull Game game;

    private final @NotNull SetRallyPointCommandType commandType;

    private final @NotNull PlayerActions actions;
    private final @NotNull ProductionSystem production;

    private final @NotNull CommandRequest commandRequest;
    private final @NotNull ActorCheckUtils.ActorCheck check;

    /**
     * Creates a {@link RallyAction} instance.
     *
     * @param game        the game the selected units belong to
     * @param commandType the rally command of the mod's command stream
     */
    public RallyAction(@NotNull Game game, @NotNull SetRallyPointCommandType commandType) {
        this.game = game;

        this.commandType = commandType;

        this.actions    = game.getPlayerActions();
        this.production = game.getSystem(ProductionSystem.KEY);

        this.commandRequest = new CommandRequest(commandType);
        this.check          = this::checkRallyPoint;
    }

    /**
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once
     */
    @Override
    public boolean isTargeted() {
        return true;
    }

    /**
     * Checks whether a unit is a producer: it offers the training of a unit type its type lists ({@link PlayerActions#getTrainingOffers},
     * {@link ProductionSystem#isOffered}).
     *
     * @param unit the unit
     * @return {@code true} if the unit trains units, {@code false} otherwise
     */
    public boolean isProducer(@NotNull Unit unit) {
        for (UnitType type : this.actions.getTrainingOffers(unit)) {
            if (this.production.isOffered(unit, type)) {
                return true;
            }
        }

        return false;
    }


    /**
     * Submits the action's commands. A targeted action stays the pending action of the issuer's {@link TargetingMode} while it is issued; if it
     * refuses the target, it keeps waiting for another.
     * <p>
     * Sets the rally point of every selected producer of the local player that may have one, on the target unit or the target's point.
     *
     * @param issuer the issuer with the local player, the selection and the command sink
     * @param target the target the player pointed at, or {@code null} for an action without a target
     * @param queued whether the commands queue after the units' current orders
     * @return {@code true} if a rally point was set, {@code false} if there is no target or no such producer
     */
    @Override
    public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
        if (target == null) {
            return false;
        }

        Player player = issuer.requirePlayer();
        ActionRequest request = this.commandRequest.getPreview(player);
        Unit targetUnit = target.findUnit();
        boolean issued = false;

        for (Unit unit : issuer.getSelection().getUnits()) {
            if (unit.findOwner() != player || !this.isProducer(unit) || !this.actions.checkRallyPoint(request, unit).isAllowed()) {
                continue;
            }

            if (targetUnit != null) {
                issuer.submit(this.commandType, this.commandType.create(this.game, unit, targetUnit));
            } else {
                issuer.submit(this.commandType, this.commandType.create(this.game, unit, target.getX(), target.getY()));
            }

            issued = true;
        }

        return issued;
    }

    /**
     * Finds why the action cannot run for the issuer's player and selection.
     * <p>
     * Returns the verdict of the first selected unit of the player that may have a rally point later, else that of the first selected unit of
     * the player; a unit that is not a producer gets {@link ActionVerdict#UNSUPPORTED}.
     *
     * @param issuer the issuer with the local player and the selection
     * @return the refused verdict, or {@code null} if the action may run or the player has no selected unit
     */
    @Override
    public @Nullable ActionVerdict findRefusal(@NotNull CommandIssuer issuer) {
        return ActorCheckUtils.findRefusal(issuer, this.check);
    }

    /**
     * Checks whether the game's rules let a player set the rally point of a unit.
     *
     * @param player the player
     * @param unit   the unit
     * @return the verdict, {@link ActionVerdict#UNSUPPORTED} for a unit that is not a producer
     */
    private @NotNull ActionVerdict checkRallyPoint(@NotNull Player player, @NotNull Unit unit) {
        return this.isProducer(unit) ? this.actions.checkRallyPoint(this.commandRequest.getPreview(player), unit) : ActionVerdict.UNSUPPORTED;
    }
}
