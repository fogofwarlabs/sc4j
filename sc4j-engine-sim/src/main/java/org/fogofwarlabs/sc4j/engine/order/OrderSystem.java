package org.fogofwarlabs.sc4j.engine.order;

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
import org.fogofwarlabs.sc4j.engine.hook.HookComposition;
import org.fogofwarlabs.sc4j.engine.hook.HookPoint;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Issues, queues and finishes the orders of units and dispatches the current order each tick. Players' commands and computer players give
 * orders through the player actions ({@link PlayerActions#issueOrder}), which check the owner and then
 * {@link #issue(ActionRequest, Unit, OrderType, OrderTarget, boolean)} here; a group order ({@link PlayerActions#issueGroupOrder}) gives each
 * unit its order with the group order ({@link #issue(GroupOrder, Unit, OrderType)}), so a system can give it in the group's form; behaviors,
 * combat, production and construction move a unit to its next order by their own rules ({@link #assignOrder}); what an order does is the
 * {@link OrderBehavior} the mod registers per order type in the order system's {@link OrderRegistry}.
 * <p>
 * An order is aimed at an {@link OrderTarget}: nothing, a point, a unit, or both, with the content operand the order works with if it has one.
 * {@link #issue(ActionRequest, Unit, OrderType, OrderTarget, boolean)} and {@link #checkOrder} take the request of the order ({@link ActionRequest}:
 * the issuing player, the command that carries it and whether it is a preview) and run the system's {@link OrderValidator} with it (the
 * requirement to issue the order, whether it may be queued, whether the current order may be interrupted, whether the target has what the order
 * type's {@link OrderProperties#TARGET_KIND} needs), so every caller is refused by the same rules. An order the game's rules choose for a unit
 * ({@link #assignOrder}) is not checked: the trusted path of behaviors, systems and computer players, which replaces the unit's orders or, queued,
 * is appended after them ({@link #assignOrder(Unit, OrderType, OrderTarget, boolean)}); {@link #checkAssignment} answers it without giving it.
 * <p>
 * The order state of a unit is kept by the order system, in unit columns it declares: the current order type ({@link #getOrderType}), its
 * target point and target unit, its operand ({@link #findOrderOperand}), and the queue of the orders that follow it
 * ({@link #getQueuedOrderCount}). The system keeps of a target what the order type's target kind takes; positions are world units. The engine
 * default is {@link StandardOrderSystem}; a game without order system gets {@link NoOrders}, under which no unit takes an order. The system is the
 * tick phase the mod lists where the units' orders run.
 * <p>
 * Determinism contract: the unit phase calls {@link #update} once per unit and running tick, in pool order; issuing, assigning and queuing change
 * only the named unit's queue, in call order, draw no random value and take queue nodes from the implementation's pool without allocating. The
 * group form ({@link #issue(GroupOrder, Unit, OrderType)}) may also change what the system's group form documents for the group, such as the
 * orders of the unit's attached unit, a producer's rally point, a mark on the unit or the state the game keeps for the group, in call order, and
 * draws no random value either; the default changes only the unit's queue.
 * <p>
 * The interface does not force a tick phase: the standard implementation is also a {@link TickPhase} that the mod lists by the system's key
 * (the default), and a game that runs this step inside its own sequence of another system implements the interface alone and calls its own
 * implementation where its sequence needs it.
 */
public interface OrderSystem extends GameSystem {
    /**
     * The key of the order system.
     */
    @NotNull SystemKey<OrderSystem> KEY = SystemKey.of("orders", OrderSystem.class);
    /**
     * The point a following unit may use its target at instead of following it, for example by entering it ({@link HookComposition#FIRST_ANSWER};
     * the default is that the unit follows). The engine {@link FollowBehavior} asks it in each update.
     */
    @NotNull HookPoint<FollowTargetHook> FOLLOW_TARGET = HookPoint.of("order.follow-target", FollowTargetHook.class, HookComposition.FIRST_ANSWER);

    /**
     * Returns the current order type of a unit.
     *
     * @param unit the unit
     * @return the order type, or {@code null} if the unit has no order
     */
    @Nullable OrderType getOrderType(@NotNull Unit unit);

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
     * @return the target unit, or {@code null} for a point target or a target that no longer exists
     */
    @Nullable Unit getOrderTargetUnit(@NotNull Unit unit);

    /**
     * Finds the content operand of a unit's current order, such as the building type of a build order ({@link OrderTarget#getOperand()}), so a
     * behavior reads the operand of the order it runs.
     * <p>
     * The default returns {@code null}: a system that keeps no operand of its orders.
     *
     * @param unit the unit
     * @return the operand, or {@code null} if the current order has none or the system keeps no operand
     */
    default @Nullable ContentType findOrderOperand(@NotNull Unit unit) {
        return null;
    }

    /**
     * Moves the target point of a unit's current order, for a behavior that retargets its order.
     *
     * @param unit    the unit
     * @param targetX the x coordinate of the new target point
     * @param targetY the y coordinate of the new target point
     */
    void setOrderTarget(@NotNull Unit unit, int targetX, int targetY);

    /**
     * Sets the target unit of a unit's current order, for a behavior that retargets its order.
     *
     * @param unit       the unit
     * @param targetUnit the new target unit, or {@code null} for the target point
     */
    void setOrderTargetUnit(@NotNull Unit unit, @Nullable Unit targetUnit);

    /**
     * Returns the number of orders queued after a unit's current order.
     *
     * @param unit the unit
     * @return the number of queued orders
     */
    int getQueuedOrderCount(@NotNull Unit unit);


    /**
     * Checks whether a unit may take an order now, by the system's {@link OrderValidator}, without giving it.
     *
     * @param request   the request of the order, handed to the validator as it is
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     * @param queued    whether the order would be appended after the unit's orders instead of replacing them
     * @return {@link ActionVerdict#ALLOWED} if the unit would take the order, else why not
     */
    @NotNull ActionVerdict checkOrder(@NotNull ActionRequest request, @NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target,
                                      boolean queued);

    /**
     * Gives a unit an order after checking it ({@link #checkOrder}): the order replaces the unit's orders and becomes current, or with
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
     * Gives a unit of a group order the order chosen for it ({@link PlayerActions#issueGroupOrder}) in the group's form: the group order holds
     * the request, the order type the group was asked for, the group's target, whether the orders are queued, the units of the group and the
     * state the game keeps for the group ({@link GroupOrder}), so a system can give the unit its order as the group needs it, for example at a
     * destination in the group's formation, with an order of the unit's attached unit or with a producer's rally point. The player actions
     * checked before that the request's player owns the unit. A preview request is only checked and changes nothing.
     * <p>
     * The default gives the order on its own ({@link #issue(ActionRequest, Unit, OrderType, OrderTarget, boolean)}) with the group's request,
     * target and queueing.
     *
     * @param group     the group order that runs
     * @param unit      the unit of the group
     * @param orderType the order type chosen for the unit
     * @return {@link ActionVerdict#ALLOWED} if the unit took the order (or would take it, for a preview), {@link ActionVerdict#QUEUE_FULL} if no queued order is left, else why not
     */
    default @NotNull ActionVerdict issue(@NotNull GroupOrder group, @NotNull Unit unit, @NotNull OrderType orderType) {
        return this.issue(group.getRequest(), unit, orderType, group.getTarget(), group.isQueued());
    }

    /**
     * Checks whether a unit would take an order the game's rules chose now ({@link #assignOrder(Unit, OrderType, OrderTarget, boolean)}), without
     * giving it and without the validator: what a preview on the trusted path of the player actions answers
     * ({@link PlayerActions#assignOrder(ActionRequest, Unit, OrderType, OrderTarget, boolean)}).
     * <p>
     * The default allows every order, for a system that takes every assigned order. A system that refuses an assigned order, such as a queued order
     * with no queued order left, answers here by the same rules.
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
     * Replaces a unit's orders with an order the game's rules chose, without checking it: a behavior or a system moves a unit to its next order
     * through it (a worker that returns its load, a fighter that attacks what came near, a new unit that goes to its rally point).
     * <p>
     * The default assigns the order without queueing it ({@link #assignOrder(Unit, OrderType, OrderTarget, boolean)}). A system implements the
     * form with {@code queued}; an override of this form gives the same result as that form without queueing, so behaviors, systems and the
     * player actions take the same path.
     *
     * @param unit      the unit
     * @param orderType the order type
     * @param target    what the order is aimed at, with its operand
     */
    default void assignOrder(@NotNull Unit unit, @NotNull OrderType orderType, @NotNull OrderTarget target) {
        this.assignOrder(unit, orderType, target, false);
    }

    /**
     * Gives a unit an order the game's rules chose, without checking it: the order replaces the unit's orders and becomes current, or with
     * {@code queued} is appended after them by the system's queue rules. A behavior or a system moves a unit to its next order through it, and a
     * computer player gives or queues an order its rules chose through the trusted path of the player actions
     * ({@link PlayerActions#assignOrder(ActionRequest, Unit, OrderType, OrderTarget, boolean)}).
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
     * Runs the current order of one unit for one tick.
     *
     * @param unit the unit
     */
    void update(@NotNull Unit unit);

    /**
     * Removes the current and the queued orders of a unit, for example of a unit that leaves the game or changes owner; the queued orders return
     * to the order pool.
     *
     * @param unit the unit
     */
    void removeOrders(@NotNull Unit unit);
}
