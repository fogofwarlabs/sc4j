package org.fogofwarlabs.sc4j.engine.economy;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Carries out the steps of a worker's gathering trip for {@link GatherBehavior} and {@link ReturnResourcesBehavior}: the optional operations
 * of a {@link HarvestSystem} ({@link HarvestSystem#findTrips()}).
 * <p>
 * Determinism contract: a step changes only the named worker, its container and its owner's resources, draws no random value and allocates
 * nothing.
 */
public interface HarvestTrips {
    /**
     * Sets the container a worker gathers from, and restarts its gathering trip.
     *
     * @param worker    the worker
     * @param container the container, or {@code null} for none
     */
    void setGatherTarget(@NotNull Unit worker, @Nullable Unit container);

    /**
     * Runs one tick of a worker's gathering at a container in reach.
     *
     * @param worker    the worker, which carries nothing of another kind
     * @param container the container, which holds resources
     * @return {@code true} if the trip is complete and the worker carries resources, {@code false} if it goes on
     */
    boolean gather(@NotNull Unit worker, @NotNull Unit container);

    /**
     * Delivers what a worker carries to its owner.
     *
     * @param worker the worker
     * @return the delivered amount, {@code 0} if the worker carried nothing or has no owner
     */
    int deliver(@NotNull Unit worker);
}
