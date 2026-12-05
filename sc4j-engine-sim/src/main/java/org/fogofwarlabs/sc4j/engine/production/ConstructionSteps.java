package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Carries out the steps of a worker's build order that the engine build order takes ({@link BuildBehavior}): the optional operations of a
 * {@link ConstructionSystem} ({@link ConstructionSystem#findSteps()}). A game whose workers build by orders of its own serves the construction
 * view, its checks and its orders alone and none of these steps.
 * <p>
 * Determinism contract: a placement checks the building and spends its cost in that order and changes nothing when the check fails; the steps
 * change only the named worker and building, in call order, draw no random value and allocate nothing.
 */
public interface ConstructionSteps {
    /**
     * Places a building under construction for a worker's owner at a site after checking it
     * ({@link ConstructionSystem#checkConstruction(Unit, UnitType, int, int)}) and spending its cost; the step of the worker's build order that
     * reached the site.
     *
     * @param worker the worker, the actor of the check
     * @param type   the building type
     * @param x      the x coordinate of the site's center
     * @param y      the y coordinate of the site's center
     * @return the building, or {@code null} if no building is placed
     */
    @Nullable Unit placeBuilding(@NotNull Unit worker, @NotNull UnitType type, int x, int y);

    /**
     * Sets the building a worker constructs, after the worker placed it and stays by it.
     *
     * @param worker   the worker
     * @param building the building
     */
    void setConstructedBuilding(@NotNull Unit worker, @NotNull Unit building);

    /**
     * Clears the construction type and the constructed building of a worker, when its build order ends.
     *
     * @param worker the worker
     */
    void clearConstruction(@NotNull Unit worker);
}
