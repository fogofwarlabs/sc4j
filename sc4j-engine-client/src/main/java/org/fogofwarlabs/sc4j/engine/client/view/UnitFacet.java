package org.fogofwarlabs.sc4j.engine.client.view;

/**
 * Reads one aspect of one unit, such as its hit points or production queue, from the game's system at each call. A unit view gives a facet only
 * while the unit has the aspect ({@link UnitView#find}).
 */
public interface UnitFacet {
    /**
     * @return {@code true} if the unit has the aspect, {@code false} otherwise
     */
    boolean isPresent();
}
