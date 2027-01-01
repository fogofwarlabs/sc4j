package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Gives no unit an order: the {@link OrderSystem} of a game without orders. Every order, issued or assigned, is refused
 * ({@link ActionVerdict#UNSUPPORTED}); every unit stays without order and its target is its own position. It keeps no state, publishes no event,
 * and its phase does nothing.
 */
public final class NoOrders implements OrderSystem, TickPhase {
    /**
     * Creates a {@link NoOrders} instance.
     */
    public NoOrders() {
    }

    /**
     * Returns the current order type of a unit.
     *
     * @param unit the unit
     * @return {@code null}: no unit has an order
     */
    @Override
    public @Nullable OrderType findOrderType(@NotNull Unit unit) {
        return null;
    }

    /**
     * Returns the horizontal map position of the target of a unit's current order.
     *
     * @param unit the unit
     * @return the x coordinate of the unit's position
     */
    @Override
    public int getOrderTargetX(@NotNull Unit unit) {
        return unit.getPositionX();
    }

    /**
     * Returns the vertical map position of the target of a unit's current order.
     *
     * @param unit the unit
     * @return the y coordinate of the unit's position
     */
    @Override
    public int getOrderTargetY(@NotNull Unit unit) {
        return unit.getPositionY();
    }

    /**
     * Returns the target unit of a unit's current order.
     *
     * @param unit the unit
     * @return {@code null}: no unit has an order
     */
    @Override
    public @Nullable Unit findOrderTargetUnit(@NotNull Unit unit) {
        return null;
    }

    /**
     * Moves the target point of a unit's current order.
     * <p>
     * No unit has an order, so nothing changes.
     *
     * @param unit    the unit
     * @param targetX the x coordinate of the new target point
     * @param targetY the y coordinate of the new target point
     */
    @Override
    public void setOrderTarget(@NotNull Unit unit, int targetX, int targetY) {
    }

    /**
     * Sets the target unit of a unit's current order.
     * <p>
     * No unit has an order, so nothing changes.
     *
     * @param unit       the unit
     * @param targetUnit the new target unit, or {@code null} for the target point
     */
    @Override
    public void setOrderTargetUnit(@NotNull Unit unit, @Nullable Unit targetUnit) {
    }

    /**
     * Sets the content operand of a unit's current order.
     * <p>
     * No unit has an order, so nothing changes.
     *
     * @param unit    the unit
     * @param operand the new operand, or {@code null} for none
     */
    @Override
    public void setOrderOperand(@NotNull Unit unit, @Nullable ContentType operand) {
    }

    /**
     * Returns the number of orders queued after a unit's current order.
     *
     * @param unit the unit
     * @return {@code 0}: no order is ever queued
     */
    @Override
    public int getQueuedOrderCount(@NotNull Unit unit) {
        return 0;
    }

    /**
     * Returns the orders queued after a unit's current order, first to last. The list is a new read-only list; its queued orders are valid until
     * the unit's orders change.
     *
     * @param unit the unit
     * @return an empty list: no order is ever queued
     */
    @Override
    public @NotNull List<@NotNull QueuedOrder> getQueuedOrders(@NotNull Unit unit) {
        return List.of();
    }


    /**
     * Resolves what this system uses from the game. Called once, after every system exists.
     * <p>
     * The system without orders uses nothing.
     *
     * @param game the game
     */
    @Override
    public void attach(@NotNull Game game) {
    }

    /**
     * Checks whether a unit may take an order by the system's {@link OrderValidator}, without giving it.
     *
     * @param request   the request of the order
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order would be appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#UNSUPPORTED}: no unit takes an order
     */
    @Override
    public @NotNull ActionVerdict checkOrder(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull OrderType orderType,
                                             @NotNull OrderTarget target, boolean queued) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Gives a unit an order after checking it ({@link #checkOrder}). The order replaces the unit's orders and becomes current, or with
     * {@code queued} is appended after them. A preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing.
     *
     * @param request   the request of the order
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#UNSUPPORTED}: no unit takes an order
     */
    @Override
    public @NotNull ActionVerdict issue(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target,
                                        boolean queued) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Checks whether a unit would take an order chosen by the game's rules ({@link #assignOrder(Unit, OrderType, OrderTarget, boolean)}), without
     * giving it and without the validator. It answers a preview of
     * {@link PlayerActions#assignOrder(ActionRequest, Unit, OrderType, OrderTarget, boolean)}.
     *
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order would be appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#UNSUPPORTED}: no unit takes an order
     */
    @Override
    public @NotNull ActionVerdict checkAssignment(@NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Gives a unit an order chosen by the game's rules, without checking it. The order replaces the unit's orders and becomes current, or with
     * {@code queued} is appended after them by the system's queue rules.
     * <p>
     * Changes nothing: no unit takes an order.
     *
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#UNSUPPORTED}: no unit takes an order
     */
    @Override
    public @NotNull ActionVerdict assignOrder(@NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued) {
        return ActionVerdict.UNSUPPORTED;
    }

    /**
     * Ends a unit's current order; the next queued order, or the idle order of the unit's type, becomes current.
     * <p>
     * No unit has an order, so nothing changes.
     *
     * @param unit the unit
     */
    @Override
    public void finishOrder(@NotNull Unit unit) {
    }

    /**
     * Runs the current order of one unit for one tick.
     * <p>
     * No unit has an order to run.
     *
     * @param unit the unit
     */
    @Override
    public void update(@NotNull Unit unit) {
    }

    /**
     * Removes the current and the queued orders of a unit; the queued orders return to the order pool.
     * <p>
     * No unit has an order, so nothing changes.
     *
     * @param unit the unit
     */
    @Override
    public void removeOrders(@NotNull Unit unit) {
    }

    /**
     * Runs this phase of the current tick.
     * <p>
     * No unit has an order to run.
     *
     * @param game the game
     */
    @Override
    public void run(@NotNull Game game) {
    }
}
