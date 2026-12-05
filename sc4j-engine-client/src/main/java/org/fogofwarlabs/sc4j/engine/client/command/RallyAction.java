package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.SetRallyPointCommandType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Sets the rally point of the selected producers: a targeted action that submits one {@link SetRallyPointCommandType} command for each selected
 * producer of the local player ({@link #isProducer}) on the target: the target unit for a unit target, else the target's point. The action is
 * refused while no selected producer may have a rally point now ({@link PlayerActions#checkRallyPoint}).
 */
public final class RallyAction implements CommandAction {
    private final @NotNull Game game;

    private final @NotNull SetRallyPointCommandType commandType;

    private final @NotNull PlayerActions actions;
    private final @NotNull ProductionOffers offers;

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

        this.actions = game.getPlayerActions();
        this.offers  = new ProductionOffers(game);

        this.commandRequest = new CommandRequest(commandType);
        this.check          = this::checkRallyPoint;
    }

    /**
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once: a rally point needs a target
     */
    @Override
    public boolean isTargeted() {
        return true;
    }

    /**
     * Checks whether a unit is a producer, which a rally point serves ({@link ProductionOffers#isProducer}).
     *
     * @param unit the unit
     * @return {@code true} if the unit trains units, {@code false} otherwise
     */
    public boolean isProducer(@NotNull Unit unit) {
        return this.offers.isProducer(unit);
    }


    /**
     * Submits the action's commands. A targeted action is still the waiting action of the issuer's {@link TargetingMode} while it is
     * issued; it may refuse the target (for example a place a building cannot stand on), and then it keeps waiting for another.
     * <p>
     * Sets the rally point of every selected producer of the local player that may have one now, on the target unit or the target's point.
     *
     * @param issuer the issuer: the local player, the selection and the command sink
     * @param target the target the player pointed at, or {@code null} for an action without a target
     * @param queued whether the commands queue after the units' current orders (Shift held)
     * @return {@code true} if a rally point was set, {@code false} without target or without such a producer
     */
    @Override
    public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
        if (target == null) {
            return false;
        }

        Player player = issuer.requirePlayer();
        ActionRequest request = this.commandRequest.getPreview(player);
        Unit targetUnit = target.getUnit();
        boolean issued = false;

        for (Unit unit : issuer.getSelection().getUnits()) {
            if (unit.getOwner() != player || !this.isProducer(unit) || !this.actions.checkRallyPoint(request, unit).isAllowed()) {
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
     * Finds why the action cannot run now for the issuer's player and selection: the verdict of the game's rules.
     * <p>
     * The verdict of the first selected producer of the player while none may have a rally point now.
     *
     * @param issuer the issuer: the local player and the selection
     * @return the refused verdict, or {@code null} if the action may run or no producer is selected
     */
    @Override
    public @Nullable ActionVerdict findRefusal(@NotNull CommandIssuer issuer) {
        return ActorCheckUtils.findRefusal(issuer, this.check);
    }

    /**
     * Checks whether the game's rules let a player set the rally point of a unit now: {@link ActionVerdict#UNSUPPORTED} for a unit that is not a
     * producer.
     *
     * @param player the player
     * @param unit   the unit
     * @return the verdict
     */
    private @NotNull ActionVerdict checkRallyPoint(@NotNull Player player, @NotNull Unit unit) {
        return this.isProducer(unit) ? this.actions.checkRallyPoint(this.commandRequest.getPreview(player), unit) : ActionVerdict.UNSUPPORTED;
    }
}
