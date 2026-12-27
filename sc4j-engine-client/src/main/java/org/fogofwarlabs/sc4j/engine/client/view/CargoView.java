package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Reads the passengers of one unit ({@link UnitFacets#CARGO}): the space it has for passengers, the space they take and the passengers. The facet
 * is present while the unit carries units.
 */
public interface CargoView extends UnitFacet {
    /**
     * @return the space the unit has for passengers
     */
    int getCapacity();

    /**
     * @return the space the passengers take, {@code 0} without passengers
     */
    int getLoad();

    /**
     * @return the passengers in the order they boarded, a new read-only list, empty without passengers
     */
    @NotNull List<@NotNull Unit> getPassengers();
}
