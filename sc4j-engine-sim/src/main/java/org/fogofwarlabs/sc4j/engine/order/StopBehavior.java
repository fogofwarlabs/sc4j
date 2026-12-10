package org.fogofwarlabs.sc4j.engine.order;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.jetbrains.annotations.NotNull;

/**
 * Stops a unit: the engine default behavior of a stop order.
 * {@snippet :
 * new StandardOrderSystem((game, behaviors) -> behaviors.register(stop, new StopBehavior()));
 *}
 * <p>
 * The first update stops the unit ({@link MovementSystem#stop}) and finishes the order.
 * <p>
 * Determinism contract: the behavior draws no random value and allocates nothing.
 */
public final class StopBehavior implements OrderBehavior<OrderContext> {
    /**
     * Creates a {@link StopBehavior} instance.
     */
    public StopBehavior() {
    }

    /**
     * Runs the order of one unit for one tick.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order runs
     */
    @Override
    public void update(@NotNull OrderContext context, @NotNull Unit unit) {
        context.getGame().getSystem(MovementSystem.KEY).stop(unit);
        context.getOrders().finishOrder(unit);
    }
}
