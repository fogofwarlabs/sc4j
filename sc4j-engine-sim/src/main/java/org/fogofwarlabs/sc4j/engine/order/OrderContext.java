package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Carries what an {@link OrderBehavior} needs besides its unit while the order system runs it: the game, the order system, and in an order
 * system's own context type, the further values of the current dispatch (for example the owner's controller for this tick).
 * <p>
 * An order system keeps one context per dispatch and fills it before it calls a behavior; a behavior reads it only during the call and does
 * not keep it.
 */
public interface OrderContext {
    /**
     * @return the game whose order system runs the behavior
     */
    @NotNull Game getGame();

    /**
     * @return the order system that runs the behavior, which keeps the order state of its units
     */
    @NotNull OrderSystem getOrders();

    /**
     * @return a target the behavior fills for an order it assigns or issues during the call; the order system copies what it keeps, so the same instance serves every behavior of the dispatch without allocating
     */
    @NotNull MutableOrderTarget getScratchTarget();
}
