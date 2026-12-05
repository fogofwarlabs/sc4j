package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Gives no unit an order: the {@link OrderSystem} of a game without orders, which the game definition registers when the mod registers none.
 * Every order, issued or assigned, is refused ({@link ActionVerdict#UNSUPPORTED}) and changes nothing, so every unit stays without order and its
 * target is its own position. It keeps no state, and its phase does nothing.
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
    public @Nullable OrderType getOrderType(@NotNull Unit unit) {
        return null;
    }

    /**
     * Returns the horizontal map position of the target of a unit's current order.
     *
     * @param unit the unit
     * @return the x coordinate of the unit's position, as no unit has an order
     */
    @Override
    public int getOrderTargetX(@NotNull Unit unit) {
        return unit.getPositionX();
    }

    /**
     * Returns the vertical map position of the target of a unit's current order.
     *
     * @param unit the unit
     * @return the y coordinate of the unit's position, as no unit has an order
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
    public @Nullable Unit getOrderTargetUnit(@NotNull Unit unit) {
        return null;
    }

    /**
     * Moves the target point of a unit's current order, for a behavior that retargets its order.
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
     * Sets the target unit of a unit's current order, for a behavior that retargets its order.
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
     * Checks whether a unit may take an order now, by the system's {@link OrderValidator}, without giving it.
     *
     * @param request   the request of the order, handed to the validator as it is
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
     * Gives a unit an order after checking it ({@link #checkOrder}): the order replaces the unit's orders and becomes current, or with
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
     * Checks whether a unit would take an order the game's rules chose now ({@link #assignOrder(Unit, OrderType, OrderTarget, boolean)}), without
     * giving it and without the validator: what a preview on the trusted path of the player actions answers
     * ({@link PlayerActions#assignOrder(ActionRequest, Unit, OrderType, OrderTarget, boolean)}).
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
     * Gives a unit an order the game's rules chose, without checking it: the order replaces the unit's orders and becomes current, or with
     * {@code queued} is appended after them by the system's queue rules. A behavior or a system moves a unit to its next order through it, and a
     * computer player gives or queues an order its rules chose through the trusted path of the player actions
     * ({@link PlayerActions#assignOrder(ActionRequest, Unit, OrderType, OrderTarget, boolean)}).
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
     * Removes the current and the queued orders of a unit, for example of a unit that leaves the game or changes owner; the queued orders return
     * to the order pool.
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
