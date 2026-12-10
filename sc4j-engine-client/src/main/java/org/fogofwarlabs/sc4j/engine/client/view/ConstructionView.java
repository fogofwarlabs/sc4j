package org.fogofwarlabs.sc4j.engine.client.view;

/**
 * Reads the construction progress of one building ({@link UnitFacets#CONSTRUCTION}). The facet is present while the building is under
 * construction.
 */
public interface ConstructionView extends UnitFacet {
    /**
     * @return how far the construction is, from {@code 0} (just placed) to {@code 1} (complete)
     */
    float getProgress();
}
