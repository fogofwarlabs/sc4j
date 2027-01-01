package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.action.ActionRequest;
import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.action.GroupOrder;
import org.fogofwarlabs.sc4j.engine.action.PlayerActions;
import org.fogofwarlabs.sc4j.engine.content.definition.OrderProperties;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.OrderType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.game.tick.TickPhase;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Issues, queues and finishes the orders of units and runs the current order of each unit every tick. What an order does is the
 * {@link OrderBehavior} registered per order type in the system's {@link OrderRegistry}. Orders enter in three ways:
 * <ul>
 *     <li>{@link #issue(ActionRequest, Unit, OrderType, OrderTarget, boolean)} checks an order with the system's {@link OrderValidator} and
 *     gives it; the player actions ({@link PlayerActions#issueOrder}) check the owner first;</li>
 *     <li>{@link #issue(GroupOrder, Unit, OrderType)} gives a unit of a group order ({@link PlayerActions#issueGroupOrder}) its order in the
 *     group's form;</li>
 *     <li>{@link #assignOrder} gives an order chosen by the game's rules without the validator; {@link #checkAssignment} checks it without
 *     giving it.</li>
 * </ul>
 * The system keeps the order state of a unit: the current order type ({@link #findOrderType}), its target point, target unit and operand
 * ({@link #findOrderOperand}), and the queued orders ({@link #getQueuedOrderCount}, {@link #getQueuedOrders}). It keeps of a target what the
 * order type's {@link OrderProperties#TARGET_KIND} takes; positions are world units. A unit in the game off the map ({@link Unit#isInWorld()})
 * runs no order behavior. The engine default is {@link StandardOrderSystem}; a game without order system gets {@link NoOrders}.
 * <p>
 * Determinism contract: the unit phase calls {@link #update} once per unit and running tick, in pool order. Issuing, assigning and queuing
 * change only the named unit's queue, in call order, draw no random value and allocate nothing. The group form may also change what an
 * implementation documents for the group, in call order, and draws no random value.
 * <p>
 * The engine default implementation is also a {@link TickPhase}; a game that runs this step inside its own sequence implements the interface
 * alone.
 * <p>
 * Events: an implementation that gives orders asks {@link OrderIssuingEvent} before it gives an issued order the validator allowed, announces
 * every order a unit takes, issued or assigned, with {@link OrderIssuedEvent}, every order that became current with
 * {@link OrderStartedEvent} before it starts, and every order it does not give with {@link OrderRefusedEvent}. A preview publishes no event.
 */
public interface OrderSystem extends GameSystem {
    /**
     * The key of the order system.
     */
    @NotNull SystemKey<OrderSystem> KEY = SystemKey.of("orders", OrderSystem.class, NoOrders::new);

    /**
     * Returns the current order type of a unit.
     *
     * @param unit the unit
     * @return the order type, or {@code null} if the unit has no order
     */
    @Nullable OrderType findOrderType(@NotNull Unit unit);

    /**
     * Returns the horizontal map position of the target of a unit's current order.
     *
     * @param unit the unit
     * @return the x coordinate of the target point
     */
    int getOrderTargetX(@NotNull Unit unit);

    /**
     * Returns the vertical map position of the target of a unit's current order.
     *
     * @param unit the unit
     * @return the y coordinate of the target point
     */
    int getOrderTargetY(@NotNull Unit unit);

    /**
     * Returns the target unit of a unit's current order.
     *
     * @param unit the unit
     * @return the target unit, or {@code null} for a point target or a removed target unit
     */
    @Nullable Unit findOrderTargetUnit(@NotNull Unit unit);

    /**
     * Finds the content operand of a unit's current order ({@link OrderTarget#findOperand()}).
     * <p>
     * The default returns {@code null}.
     *
     * @param unit the unit
     * @return the operand, or {@code null} if the current order has none or the system keeps no operand
     */
    default @Nullable ContentType findOrderOperand(@NotNull Unit unit) {
        return null;
    }

    /**
     * Moves the target point of a unit's current order.
     *
     * @param unit    the unit
     * @param targetX the x coordinate of the new target point
     * @param targetY the y coordinate of the new target point
     */
    void setOrderTarget(@NotNull Unit unit, int targetX, int targetY);

    /**
     * Sets the target unit of a unit's current order.
     *
     * @param unit       the unit
     * @param targetUnit the new target unit, or {@code null} for the target point
     */
    void setOrderTargetUnit(@NotNull Unit unit, @Nullable Unit targetUnit);

    /**
     * Sets the content operand of a unit's current order ({@link OrderTarget#findOperand()}).
     * <p>
     * The default throws {@link UnsupportedOperationException}: the system keeps no operand.
     *
     * @param unit    the unit
     * @param operand the new operand, or {@code null} for none
     * @throws IllegalArgumentException      if the operand is not registered in the game content
     * @throws UnsupportedOperationException if the system keeps no operand
     */
    default void setOrderOperand(@NotNull Unit unit, @Nullable ContentType operand) {
        throw Exceptions.newUnsupportedOperationException("The order system {0} keeps no order operand.", this.getClass().getName());
    }

    /**
     * Returns the number of orders queued after a unit's current order.
     *
     * @param unit the unit
     * @return the number of queued orders
     */
    int getQueuedOrderCount(@NotNull Unit unit);

    /**
     * Returns the orders queued after a unit's current order, first to last. The list is a new read-only list; its queued orders are valid until
     * the unit's orders change.
     *
     * @param unit the unit
     * @return the queued orders, empty if the unit has none
     */
    @NotNull List<@NotNull QueuedOrder> getQueuedOrders(@NotNull Unit unit);


    /**
     * Checks whether a unit may take an order by the system's {@link OrderValidator}, without giving it.
     *
     * @param request   the request of the order
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order would be appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit would take the order, else why not
     */
    @NotNull ActionVerdict checkOrder(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target,
                                      boolean queued);

    /**
     * Gives a unit an order after checking it ({@link #checkOrder}). The order replaces the unit's orders and becomes current, or with
     * {@code queued} is appended after them. A preview request ({@link ActionRequest#isPreview()}) is only checked and changes nothing.
     *
     * @param request   the request of the order
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the order was given (or would be, for a preview), {@link ActionVerdict#QUEUE_FULL} if no queued order is left, else why not
     */
    @NotNull ActionVerdict issue(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target,
                                 boolean queued);

    /**
     * Gives a unit of a group order the order chosen for it ({@link PlayerActions#issueGroupOrder}) in the group's form. The group order
     * ({@link GroupOrder}) holds the request, the requested order type, the target, the queueing, the units and the group state. The caller has
     * checked that the request's player owns the unit. A preview request is only checked and changes nothing.
     * <p>
     * The default calls {@link #issue(ActionRequest, Unit, OrderType, OrderTarget, boolean)} with the group's request, target and queueing.
     *
     * @param group     the group order
     * @param unit      the unit of the group
     * @param orderType the order type chosen for the unit
     * @return {@link ActionVerdict#ALLOWED} if the unit took the order (or would take it, for a preview), {@link ActionVerdict#QUEUE_FULL} if no queued order is left, else why not
     */
    default @NotNull ActionVerdict issue(@NotNull GroupOrder group, @NotNull Unit unit, @NotNull OrderType orderType) {
        return this.issue(group.getRequest(), unit, orderType, group.getTarget(), group.isQueued());
    }

    /**
     * Checks whether a unit would take an order chosen by the game's rules ({@link #assignOrder(Unit, OrderType, OrderTarget, boolean)}), without
     * giving it and without the validator. It answers a preview of
     * {@link PlayerActions#assignOrder(ActionRequest, Unit, OrderType, OrderTarget, boolean)}.
     * <p>
     * The default allows every order.
     *
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order would be appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit would take the order, {@link ActionVerdict#QUEUE_FULL} if no queued order is left, else why not
     */
    default @NotNull ActionVerdict checkAssignment(@NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued) {
        return ActionVerdict.ALLOWED;
    }

    /**
     * Replaces a unit's orders with an order chosen by the game's rules, without checking it.
     * <p>
     * The default calls {@link #assignOrder(Unit, OrderType, OrderTarget, boolean)} without queueing; an override gives the same result.
     *
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     */
    default void assignOrder(@NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target) {
        this.assignOrder(unit, orderType, target, false);
    }

    /**
     * Gives a unit an order chosen by the game's rules, without checking it. The order replaces the unit's orders and becomes current, or with
     * {@code queued} is appended after them by the system's queue rules.
     *
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order is appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit took the order, {@link ActionVerdict#QUEUE_FULL} if no queued order is left, else why not
     */
    @NotNull ActionVerdict assignOrder(@NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target, boolean queued);

    /**
     * Ends a unit's current order; the next queued order, or the idle order of the unit's type, becomes current.
     *
     * @param unit the unit
     */
    void finishOrder(@NotNull Unit unit);

    /**
     * Runs the current order of one unit for one tick; a unit in the game off the map ({@link Unit#isInWorld()}) runs nothing.
     *
     * @param unit the unit
     */
    void update(@NotNull Unit unit);

    /**
     * Removes the current and the queued orders of a unit; the queued orders return to the order pool.
     *
     * @param unit the unit
     */
    void removeOrders(@NotNull Unit unit);
}
