package org.fogofwarlabs.sc4j.engine.economy;

import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.spatial.UnitFilter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds what each resource container ({@link UnitTag#RESOURCE_CONTAINER}) holds and what each worker carries, and carries out the steps of a
 * worker's gathering trip that {@link GatherBehavior} and {@link ReturnResourcesBehavior} take: the carried resources ({@link #setCarried}), the
 * container a worker gathers from ({@link #setGatherTarget}), gathering ({@link #gather}) and delivering ({@link #deliver}). An implementation
 * whose workers gather by orders of their own throws {@link UnsupportedOperationException} from these steps.
 * <p>
 * A unit in the game off the map ({@link Unit#isInWorld()}) takes no part in harvesting: a search finds it neither as container nor as drop-off,
 * and it reaches no unit and no unit reaches it ({@link #isInReach}).
 * <p>
 * The system publishes a {@link ResourcesGatheredEvent} when a worker's gathering trip ends with the amount it took ({@link #gather}), and a
 * {@link ResourcesDeliveredEvent} when a worker delivers ({@link #deliver}).
 * <p>
 * Positions are world units.
 * <p>
 * Determinism contract: the queries read the simulation state only, draw no random value and allocate nothing; a search visits the units in the
 * order its implementation documents. A step changes only the named worker, its container and its owner's resources, draws no random value and
 * allocates nothing.
 */
public interface HarvestSystem extends GameSystem {
    /**
     * The key of the harvest system.
     */
    @NotNull SystemKey<HarvestSystem> KEY = SystemKey.of("harvest", HarvestSystem.class);

    /**
     * Fills a resource container.
     *
     * @param container the container unit
     * @param kind      the kind of resource it holds
     * @param amount    the amount it holds, at least {@code 0}
     */
    void setResources(@NotNull Unit container, @NotNull ResourceKind kind, int amount);

    /**
     * Sets what a worker carries.
     *
     * @param worker the worker unit
     * @param kind   the kind of resource it carries, or {@code null} for none
     * @param amount the amount it carries, at least {@code 0}; {@code 0} or no kind carries nothing
     * @throws UnsupportedOperationException if the system carries out no gathering trips
     */
    void setCarried(@NotNull Unit worker, @Nullable ResourceKind kind, int amount);

    /**
     * Returns the kind of resource a container holds.
     *
     * @param container the container unit
     * @return the kind, or {@code null} if the unit is no resource container; an emptied container (amount {@code 0}) keeps its kind
     */
    @Nullable ResourceKind findResourceKind(@NotNull Unit container);

    /**
     * Returns the amount a container holds.
     *
     * @param container the container unit
     * @return the amount, {@code 0} if the unit is no resource container or is emptied
     */
    int getResourceAmount(@NotNull Unit container);

    /**
     * Returns the kind of resource a worker carries.
     *
     * @param worker the worker unit
     * @return the kind, or {@code null} if the worker carries nothing
     */
    @Nullable ResourceKind findCarriedKind(@NotNull Unit worker);

    /**
     * Returns the amount a worker carries.
     *
     * @param worker the worker unit
     * @return the amount, {@code 0} if the worker carries nothing
     */
    int getCarriedAmount(@NotNull Unit worker);

    /**
     * Finds the resource container nearest to a point that holds resources and that a filter accepts.
     *
     * @param kind   the kind of resource, or {@code null} for any
     * @param x      the x coordinate of the point
     * @param y      the y coordinate of the point
     * @param range  the largest distance in world units from the point
     * @param filter selects the candidate containers, {@link UnitFilter#ANY} for every container
     * @return the container, the first the search visits among equally near ones, or {@code null} if none is within the range
     */
    @Nullable Unit findResourceContainer(@Nullable ResourceKind kind, int x, int y, int range, @NotNull UnitFilter filter);

    /**
     * Finds where a worker delivers what it carries.
     *
     * @param worker the worker
     * @return the drop-off, or {@code null} if the worker's owner has none for what it carries
     */
    @Nullable Unit findDropOff(@NotNull Unit worker);

    /**
     * Returns the container a worker gathers from.
     *
     * @param worker the worker
     * @return the container, or {@code null} if the worker has none, or its container left the game or the map, or holds nothing
     */
    @Nullable Unit findGatherTarget(@NotNull Unit worker);

    /**
     * Sets the container a worker gathers from, and restarts its gathering trip.
     *
     * @param worker    the worker
     * @param container the container, or {@code null} for none
     * @throws UnsupportedOperationException if the system carries out no gathering trips
     */
    void setGatherTarget(@NotNull Unit worker, @Nullable Unit container);


    /**
     * Checks whether a worker is close enough to a container or drop-off to gather or deliver.
     *
     * @param worker the worker
     * @param target the container or drop-off
     * @return {@code true} if the worker reaches the target, {@code false} otherwise
     */
    boolean isInReach(@NotNull Unit worker, @NotNull Unit target);


    /**
     * Runs one tick of a worker's gathering at a container in reach. A completed trip publishes a {@link ResourcesGatheredEvent}.
     *
     * @param worker    the worker, which carries nothing of another kind
     * @param container the container, which holds resources
     * @return {@code true} if the trip is complete and the worker carries resources, {@code false} if it goes on
     * @throws UnsupportedOperationException if the system carries out no gathering trips
     */
    boolean gather(@NotNull Unit worker, @NotNull Unit container);

    /**
     * Delivers what a worker carries to its owner at a drop-off. A delivery of a positive amount publishes a {@link ResourcesDeliveredEvent}.
     *
     * @param worker  the worker
     * @param dropOff the drop-off the worker delivers to
     * @return the delivered amount, {@code 0} if the worker carried nothing or has no owner
     * @throws UnsupportedOperationException if the system carries out no gathering trips
     */
    int deliver(@NotNull Unit worker, @NotNull Unit dropOff);
}
