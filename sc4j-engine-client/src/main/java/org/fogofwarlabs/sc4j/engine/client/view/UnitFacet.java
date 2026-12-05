package org.fogofwarlabs.sc4j.engine.client.view;

/**
 * Reads one aspect of one unit for the client, without a way to change it: for example its hit points, its production queue or the resources
 * it carries. A facet reads the interface of the game's system that keeps the aspect, at each call, so it stays current while the game runs. A
 * unit view gives a facet only while the unit has the aspect ({@link #isPresent}, {@link UnitView#find}).
 */
public interface UnitFacet {
    /**
     * @return {@code true} if the unit has the aspect now (for example a rally point or a research in progress), {@code false} otherwise
     */
    boolean isPresent();
}
