package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.entity.UnitLifecycleState;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.movement.MotionState;
import org.fogofwarlabs.sc4j.engine.movement.MovementSystem;
import org.fogofwarlabs.sc4j.engine.order.OrderBehavior;
import org.fogofwarlabs.sc4j.engine.order.OrderContext;
import org.fogofwarlabs.sc4j.engine.path.PathfindingSystem;
import org.jetbrains.annotations.NotNull;

/**
 * Walks a worker to a building site and places the building there with a construction system that carries out the build-order steps
 * ({@link ConstructionSystem#requireSteps()}): the engine default behavior of a worker's build order. A mod registers it for each build order type
 * of its construction settings ({@link StandardConstructionSystem.Builder#setBuildOrder}, {@link StandardConstructionSystem.Builder#addBuildOrder})
 * with the reach of its workers and whether a worker stays at the building until it is complete; the construction system issues the order
 * ({@link ConstructionSystem#orderConstruction}).
 * {@snippet :
 * behaviors.register(build, new BuildBehavior(game.getSystem(ConstructionSystem.KEY), 8, true));
 *}
 * <p>
 * The building type is the worker's construction type ({@link ConstructionSystem#getConstructionType}) and the site the order's target
 * point, the center of the building. Each update: a worker that constructs a building stays by it while it is under construction, when the
 * behavior keeps workers there, and ends the order otherwise or once the building is complete or gone; a worker without construction type ends
 * the order; a worker out of reach of the site ({@link ConstructionSystem#isNearSite}) walks to it and ends the order when the site cannot
 * be reached ({@link PathfindingSystem#isReachable}) or it stands still out of reach; a worker in reach stops and
 * places the building ({@link ConstructionSteps#placeBuilding}), and ends the order when the placement fails (the site is blocked or the
 * owner cannot pay) or when it does not stay. An ended order clears the worker's construction.
 * <p>
 * Determinism contract: the behavior draws no random value and allocates nothing.
 */
public final class BuildBehavior implements OrderBehavior<OrderContext> {
    private final @NotNull ConstructionSystem construction;
    private final @NotNull ConstructionSteps steps;

    private final int reach;
    private final boolean builderStays;

    /**
     * Creates a {@link BuildBehavior} instance.
     *
     * @param construction the construction system of the game, which carries out the build-order steps
     * @param reach        the largest distance in world units between a worker and the building's footprint at which it places the building
     * @param builderStays whether a worker stays by its building until it is complete, instead of leaving once it is placed
     * @throws IllegalStateException if the construction system carries out no build-order steps
     */
    public BuildBehavior(@NotNull ConstructionSystem construction, int reach, boolean builderStays) {
        this.construction = construction;
        this.steps        = construction.requireSteps();

        this.reach        = reach;
        this.builderStays = builderStays;
    }

    /**
     * Runs the order of one unit for one tick.
     *
     * @param context the context of the dispatch
     * @param unit    the unit whose order runs
     */
    @Override
    public void update(@NotNull OrderContext context, @NotNull Unit unit) {
        Game game = context.getGame();
        Unit building = this.construction.getConstructedBuilding(unit);

        if (building != null) {
            if (!this.builderStays || building.getLifecycleState() != UnitLifecycleState.UNDER_CONSTRUCTION) {
                this.end(context, unit);
            }

            return;
        }

        UnitType type = this.construction.getConstructionType(unit);

        if (type == null) {
            this.end(context, unit);

            return;
        }

        int siteX = context.getOrders().getOrderTargetX(unit);
        int siteY = context.getOrders().getOrderTargetY(unit);

        MovementSystem movement = game.getSystem(MovementSystem.KEY);
        MotionState motion = movement.requireMotionState();

        if (!this.construction.isNearSite(unit, type, siteX, siteY, this.reach)) {
            if (!game.getSystem(PathfindingSystem.KEY).isReachable(unit, siteX, siteY)) {
                this.end(context, unit);
            } else if (motion.getMovementDestinationX(unit) != siteX || motion.getMovementDestinationY(unit) != siteY) {
                movement.setDestination(unit, siteX, siteY);
            } else if (movement.isAtDestination(unit)) {
                this.end(context, unit);
            }

            return;
        }

        movement.stop(unit);

        Unit placed = this.steps.placeBuilding(unit, type, siteX, siteY);

        if (placed == null || !this.builderStays) {
            this.end(context, unit);

            return;
        }

        this.steps.setConstructedBuilding(unit, placed);
    }

    private void end(@NotNull OrderContext context, @NotNull Unit unit) {
        this.steps.clearConstruction(unit);
        context.getOrders().finishOrder(unit);
    }
}
