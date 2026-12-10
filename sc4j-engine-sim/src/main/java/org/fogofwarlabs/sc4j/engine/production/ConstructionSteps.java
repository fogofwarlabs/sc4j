package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Performs the steps of the engine worker build order ({@link BuildBehavior}); optional operations of a {@link ConstructionSystem}
 * ({@link ConstructionSystem#findSteps()}).
 * <p>
 * A placement checks the building, then spends its cost, and changes nothing when the check fails. The steps change only the named worker
 * and building, draw no random value and allocate nothing.
 */
public interface ConstructionSteps {
    /**
     * Places a building under construction for a worker's owner at a site after checking it
     * ({@link ConstructionSystem#checkConstruction(Unit, UnitType, int, int)}) and spending its cost.
     *
     * @param worker the worker, the actor of the check
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return the building, or {@code null} if no building is placed
     */
    @Nullable Unit placeBuilding(@NotNull Unit worker, @NotNull UnitType type, int x, int y);

    /**
     * Sets the building a worker constructs.
     *
     * @param worker   the worker
     * @param building the building
     */
    void setConstructedBuilding(@NotNull Unit worker, @NotNull Unit building);

    /**
     * Clears the construction type and the constructed building of a worker.
     *
     * @param worker the worker
     */
    void clearConstruction(@NotNull Unit worker);
}
