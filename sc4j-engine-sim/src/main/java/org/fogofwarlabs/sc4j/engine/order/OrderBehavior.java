package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

/**
 * Defines what a unit does while its current order has one order type. A mod registers one behavior per order type in an
 * {@link OrderRegistry}; one instance may serve several order types.
 * <p>
 * A behavior is stateless and allocates nothing per call. It reads and retargets the order state of its unit through
 * {@link OrderContext#getOrders()}.
 * <p>
 * Determinism contract: a behavior changes the game only through its unit, the game's systems and the game's random generator, in the order
 * its code states; it never depends on the identity hash or on iteration over hash-ordered collections.
 *
 * @param <C> the context type of the order system
 */
@FunctionalInterface
public interface OrderBehavior<C extends OrderContext> {
    /**
     * Starts the order of a unit when it becomes the unit's current order.
     * <p>
     * {@link StandardOrderSystem} calls it right after {@link OrderSystem#issue} or {@link OrderSystem#finishOrder} made the order current, with
     * the order's target on the unit. The default does nothing.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order starts
     */
    default void start(@NotNull C context, @NotNull Unit unit) {
    }

    /**
     * Runs the order of one unit for one tick.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order runs
     */
    void update(@NotNull C context, @NotNull Unit unit);
}
