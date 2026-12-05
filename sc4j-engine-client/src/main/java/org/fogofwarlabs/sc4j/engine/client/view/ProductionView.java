package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the production queue of one unit for the client ({@link UnitFacets#PRODUCTION}): its capacity, its entries, the progress of the front
 * entry and why the front entry waits. The facet is present for a unit with a queue.
 */
public interface ProductionView extends UnitFacet {
    /**
     * @return how many entries the queue holds at most
     */
    int getQueueCapacity();

    /**
     * @return how many entries the queue holds now
     */
    int getQueueLength();

    /**
     * Returns the unit type of one entry of the queue, the entry in progress in slot {@code 0}.
     *
     * @param slot the queue slot, below the queue length
     * @return the unit type
     * @throws IndexOutOfBoundsException if the slot is not below the queue length
     */
    @NotNull UnitType getQueuedType(int slot);

    /**
     * @return how far the front entry is, from {@code 0} (not started) to {@code 1} (done)
     */
    float getProgress();

    /**
     * Returns why the front entry waits, as the game's rules say: the verdict of the capacity the entry waits for, {@link ActionVerdict#ALLOWED}
     * while it does not wait.
     *
     * @return the verdict
     */
    @NotNull ActionVerdict getWaitingVerdict();
}
