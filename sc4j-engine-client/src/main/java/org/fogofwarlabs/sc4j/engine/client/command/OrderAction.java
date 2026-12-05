package org.fogofwarlabs.sc4j.engine.client.command;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.order.MutableOrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives the selected units one order type: an action, targeted or not, that submits one {@link IssueOrderCommandType} command for each selected
 * unit of the local player the game's rules let take the order at its target ({@link PlayerActions#checkOrder}). A targeted order aims at the
 * target unit or position, an untargeted one at the unit's own position; with a point order type, a target without unit issues that type instead
 * (for example attack-move for attack). The action is refused ({@link #findRefusal}) while no selected unit may take the order.
 */
public final class OrderAction implements CommandAction {
    private final @NotNull Game game;

    private final @NotNull IssueOrderCommandType commandType;
    private final @NotNull OrderType orderType;
    private final @Nullable OrderType pointOrderType;
    private final boolean targeted;

    private final @NotNull PlayerActions actions;

    private final @NotNull CommandRequest commandRequest;
    private final @NotNull ActorCheckUtils.ActorCheck check;

    private final @NotNull MutableOrderTarget scratchTarget;

    /**
     * Creates an {@link OrderAction} instance without a point order type.
     *
     * @param game        the game the selected units belong to
     * @param commandType the order command of the mod's command stream
     * @param orderType   the order type
     * @param targeted    whether the order needs a target the player points at
     */
    public OrderAction(@NotNull Game game, @NotNull IssueOrderCommandType commandType, @NotNull OrderType orderType, boolean targeted) {
        this(game, commandType, orderType, null, targeted);
    }

    /**
     * Creates an {@link OrderAction} instance.
     *
     * @param game           the game the selected units belong to
     * @param commandType    the order command of the mod's command stream
     * @param orderType      the order type
     * @param pointOrderType the order type of a target without unit, or {@code null} for the order type
     * @param targeted       whether the order needs a target the player points at
     */
    public OrderAction(@NotNull Game game, @NotNull IssueOrderCommandType commandType,
                       @NotNull OrderType orderType, @Nullable OrderType pointOrderType, boolean targeted) {
        this.game = game;

        this.commandType    = commandType;
        this.orderType      = orderType;
        this.pointOrderType = pointOrderType;
        this.targeted       = targeted;

        this.actions = game.getPlayerActions();

        this.commandRequest = new CommandRequest(commandType);
        this.check          = this::checkOrder;

        this.scratchTarget = new MutableOrderTarget();
    }

    /**
     * @return the order type
     */
    public @NotNull OrderType getOrderType() {
        return this.orderType;
    }

    /**
     * @return the order type of a target without unit, or {@code null} for the order type
     */
    public @Nullable OrderType getPointOrderType() {
        return this.pointOrderType;
    }

    /**
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once
     */
    @Override
    public boolean isTargeted() {
        return this.targeted;
    }

    /**
     * Finds the order the action issues, so that the screen shows its cursor while the action waits for its target.
     *
     * @return the order type
     */
    @Override
    public @NotNull OrderType findOrderType() {
        return this.orderType;
    }


    /**
     * Submits the action's commands. A targeted action is still the waiting action of the issuer's {@link TargetingMode} while it is
     * issued; it may refuse the target (for example a place a building cannot stand on), and then it keeps waiting for another.
     * <p>
     * Submits one order command for each selected unit of the local player the game's rules let take the order: at the target, or at the unit's
     * own position without target.
     *
     * @param issuer the issuer: the local player, the selection and the command sink
     * @param target the target the player pointed at, or {@code null} for an action without a target
     * @param queued whether the commands queue after the units' current orders (Shift held)
     * @return {@code true} always: the action takes every target
     */
    @Override
    public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
        Player player = issuer.requirePlayer();
        OrderType issuedType = target != null && target.getUnit() == null && this.pointOrderType != null ? this.pointOrderType : this.orderType;
        MutableOrderTarget orderTarget = this.scratchTarget;

        for (Unit unit : issuer.getSelection().getUnits()) {
            if (target != null) {
                orderTarget.set(target.getX(), target.getY(), target.getUnit());
            } else {
                orderTarget.setPoint(unit.getPositionX(), unit.getPositionY());
            }

            if (!this.actions.checkOrder(this.commandRequest.getPreview(player), unit, issuedType, orderTarget, queued).isAllowed()) {
                continue;
            }

            issuer.submit(this.commandType, this.commandType.create(this.game, unit, issuedType, orderTarget, queued));
        }

        return true;
    }

    /**
     * Finds why the action cannot run now for the issuer's player and selection: the verdict of the game's rules.
     * <p>
     * Without a selected unit that may take the order, the verdict of the first selected unit of the player that could take it later, else of the
     * first selected unit of the player.
     *
     * @param issuer the issuer: the local player and the selection
     * @return the refused verdict, or {@code null} if the action may run
     */
    @Override
    public @Nullable ActionVerdict findRefusal(@NotNull CommandIssuer issuer) {
        return ActorCheckUtils.findRefusal(issuer, this.check);
    }

    /**
     * Checks whether the game's rules let a player give a unit the action's order now, before the player points at a target
     * ({@link PlayerActions#checkOrder}): the order aimed at the unit and its own position, a target that every order target kind takes, so the
     * verdict is about the unit, the order type and the unit's current order. The command card shows an order button by this check.
     *
     * @param player the player
     * @param unit   the unit
     * @return the verdict
     */
    public @NotNull ActionVerdict checkOrder(@NotNull Player player, @NotNull Unit unit) {
        MutableOrderTarget target = this.scratchTarget.set(unit.getPositionX(), unit.getPositionY(), unit);

        return this.actions.checkOrder(this.commandRequest.getPreview(player), unit, this.orderType, target, false);
    }
}
