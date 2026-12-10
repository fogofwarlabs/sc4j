package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.jetbrains.annotations.NotNull;

/**
 * Carries the values an {@link OrderBehavior} reads besides its unit: the game, the order system and, in an order system's own context type,
 * further values of the current dispatch.
 * <p>
 * A behavior reads the context only during the call and does not keep it.
 */
public interface OrderContext {
    /**
     * @return the game whose order system runs the behavior
     */
    @NotNull Game getGame();

    /**
     * @return the order system that runs the behavior
     */
    @NotNull OrderSystem getOrders();

    /**
     * @return a reusable target for an order the behavior assigns or issues during the call; the order system copies what it keeps
     */
    @NotNull MutableOrderTarget getScratchTarget();
}
