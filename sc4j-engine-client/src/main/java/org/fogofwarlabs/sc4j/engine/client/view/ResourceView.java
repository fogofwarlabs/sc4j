package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the resources of one unit for the client ({@link UnitFacets#RESOURCES}): what a resource container holds and what a worker carries. The
 * facet is present while the unit holds or carries resources.
 */
public interface ResourceView extends UnitFacet {
    /**
     * @return the kind of resource the unit holds, or {@code null} if it holds none
     */
    @Nullable ResourceKind getHeldKind();

    /**
     * @return the amount the unit holds, {@code 0} if it holds none
     */
    int getHeldAmount();

    /**
     * @return the kind of resource the unit carries, or {@code null} if it carries none
     */
    @Nullable ResourceKind getCarriedKind();

    /**
     * @return the amount the unit carries, {@code 0} if it carries none
     */
    int getCarriedAmount();
}
