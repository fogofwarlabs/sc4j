package org.fogofwarlabs.sc4j.engine.app.scene;

import org.fogofwarlabs.sc4j.engine.client.command.*;
import org.fogofwarlabs.sc4j.engine.combat.CombatSystem;
import org.fogofwarlabs.sc4j.engine.content.definition.UnitProperties;
import org.fogofwarlabs.sc4j.engine.content.table.TypeTable;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrder;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrders;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Orders the selected units by what a right press points at, the engine default action of the standard orders: a worker on a resource container
 * gathers, a unit on an enemy unit it can attack ({@link CombatSystem#canAttack}) attacks it, and every other press moves there, as does one whose
 * order the content does not declare. One order command goes out per selected unit of the local player that is not a building; the selected producers
 * of the player set their rally point there ({@link RallyAction}).
 */
public class StandardSmartAction implements CommandAction {
    private final @NotNull Game game;
    private final @NotNull StandardOrders orders;
    private final @NotNull IssueOrderCommandType command;
    private final @Nullable RallyAction rally;

    /**
     * Creates a {@link StandardSmartAction} instance.
     *
     * @param game    the game the selected units belong to
     * @param orders  the standard order types of the game's content
     * @param command the order command of the game's command stream
     * @param rally   the rally action of the command card, which sets the producers' rally points, or {@code null} for none
     */
    public StandardSmartAction(@NotNull Game game, @NotNull StandardOrders orders, @NotNull IssueOrderCommandType command,
                               @Nullable RallyAction rally) {
        this.game    = game;
        this.orders  = orders;
        this.command = command;
        this.rally   = rally;
    }

    /**
     * @return {@code true} if the action needs a target the player points at, {@code false} if it runs at once: the action needs its target
     */
    @Override
    public boolean isTargeted() {
        return true;
    }

    /**
     * Submits the action's commands. A targeted action stays the pending action of the issuer's
     * {@link TargetingMode} while it is issued; if it refuses the target, it keeps waiting for
     * another.
     * <p>
     * Submits one order command for each selected unit of the local player that is not a building. When the selection holds a building of
     * the player, the rally action sets the rally point of the selected producers at the target.
     *
     * @param issuer the issuer with the local player, the selection and the command sink
     * @param target the target the player pointed at, or {@code null} for an action without a target
     * @param queued whether the commands queue after the units' current orders
     * @return {@code true} if the action took the target, {@code false} if there is no target
     */
    @Override
    public boolean issue(@NotNull CommandIssuer issuer, @Nullable CommandTarget target, boolean queued) {
        if (target == null) {
            return false;
        }

        Player player = issuer.requirePlayer();
        TypeTable<UnitType> table = this.game.getContent().getTable(UnitType.KIND);
        RallyAction rallying = this.rally;
        boolean building = false;

        for (Unit unit : issuer.getSelection().getUnits()) {
            UnitType type = unit.findType();

            if (unit.findOwner() != player || type == null) {
                continue;
            }

            if (table.has(UnitProperties.TAGS, type, UnitTag.STRUCTURE)) {
                building = true;

                continue;
            }

            Unit targetUnit = target.findUnit();
            OrderType order = this.chooseOrder(unit, type, targetUnit);
            Unit orderUnit = order == this.orders.getType(StandardOrder.MOVE) ? null : targetUnit;

            issuer.submit(this.command, this.command.create(this.game, unit, order, OrderTarget.of(target.getX(), target.getY(), orderUnit), queued));
        }

        if (building && rallying != null) {
            rallying.issue(issuer, target, queued);
        }

        return true;
    }

    private @NotNull OrderType chooseOrder(@NotNull Unit unit, @NotNull UnitType type, @Nullable Unit targetUnit) {
        UnitType targetType = targetUnit != null ? targetUnit.findType() : null;

        if (targetUnit == null || targetType == null) {
            return this.orders.getType(StandardOrder.MOVE);
        }

        TypeTable<UnitType> table = this.game.getContent().getTable(UnitType.KIND);
        OrderType gather = this.orders.findType(StandardOrder.GATHER);
        OrderType attack = this.orders.findType(StandardOrder.ATTACK);
        CombatSystem combat = this.game.findSystem(CombatSystem.KEY);

        if (gather != null && table.has(UnitProperties.TAGS, type, UnitTag.WORKER) &&
            table.has(UnitProperties.TAGS, targetType, UnitTag.RESOURCE_CONTAINER)) {
            return gather;
        }

        Player owner = unit.findOwner();
        Player targetOwner = targetUnit.findOwner();

        if (attack != null && combat != null && owner != null && targetOwner != null && this.game.getRelations().isEnemy(owner, targetOwner) &&
            combat.canAttack(unit, targetUnit)) {
            return attack;
        }

        return this.orders.getType(StandardOrder.MOVE);
    }
}
