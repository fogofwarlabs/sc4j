package org.fogofwarlabs.sc4j.engine.economy;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.content.type.UnitTag;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds the resources on the map and in the hands of workers: what a resource container ({@link UnitTag#RESOURCE_CONTAINER}) holds and what a
 * worker carries. The queries are a read-only view (kinds, amounts, containers, drop-offs, reach) that the client, the computer players and the
 * gather and return orders read; the map setup fills the containers ({@link #setResources}). The steps of a worker's gathering trip are optional
 * ({@link #findTrips()}): a game whose workers gather and deliver by orders of its own implements the view alone, and the engine gather and
 * return orders ({@link GatherBehavior}, {@link ReturnResourcesBehavior}) need a system with trips.
 * <p>
 * Positions are world units.
 * <p>
 * Determinism contract: the queries read the game state only, draw no random value and allocate nothing; a search visits the units in the order
 * its implementation documents, the same in every run.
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
     * Returns the kind of resource a container holds.
     *
     * @param container the container unit
     * @return the kind, or {@code null} if the unit is no resource container; an emptied container (amount {@code 0}) keeps its kind
     */
    @Nullable ResourceKind getResourceKind(@NotNull Unit container);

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
    @Nullable ResourceKind getCarriedKind(@NotNull Unit worker);

    /**
     * Returns the amount a worker carries.
     *
     * @param worker the worker unit
     * @return the amount, {@code 0} if the worker carries nothing
     */
    int getCarriedAmount(@NotNull Unit worker);

    /**
     * Finds the resource container nearest to a point that holds resources.
     *
     * @param kind  the kind of resource, or {@code null} for any
     * @param x     the x coordinate of the point
     * @param y     the y coordinate of the point
     * @param range the largest distance in world units from the point
     * @return the container, the first the search visits among equally near ones, or {@code null} if none is within the range
     */
    @Nullable Unit findResourceContainer(@Nullable ResourceKind kind, int x, int y, int range);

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
     * @return the container, or {@code null} if the worker has none, or its container left the game or holds nothing
     */
    @Nullable Unit getGatherTarget(@NotNull Unit worker);


    /**
     * Checks whether a worker is close enough to a container or drop-off to gather or deliver.
     *
     * @param worker the worker
     * @param target the container or drop-off
     * @return {@code true} if the worker reaches the target, {@code false} otherwise
     */
    boolean isInReach(@NotNull Unit worker, @NotNull Unit target);


    /**
     * Finds the steps of a worker's gathering trip this system carries out.
     * <p>
     * The default returns {@code null}: a system whose workers gather and deliver by orders of the game's own.
     *
     * @return the trip steps, or {@code null} if the system carries out none
     */
    default @Nullable HarvestTrips findTrips() {
        return null;
    }

    /**
     * Returns the steps of a worker's gathering trip this system carries out.
     *
     * @return the trip steps
     * @throws IllegalStateException if the system carries out no trip steps
     */
    default @NotNull HarvestTrips requireTrips() {
        HarvestTrips trips = this.findTrips();

        if (trips == null) {
            throw Exceptions.newIllegalStateException("The harvest system {0} carries out no gathering trips.", this.getClass().getName());
        }

        return trips;
    }
}
