package org.fogofwarlabs.sc4j.engine.client.view;

/**
 * Reads the rally point of one producer for the client ({@link UnitFacets#RALLY_POINT}): where the units it makes go. The facet is present while
 * the producer has a rally point.
 */
public interface RallyPointView extends UnitFacet {
    /**
     * @return the world x of the rally point
     */
    int getX();

    /**
     * @return the world y of the rally point
     */
    int getY();
}
