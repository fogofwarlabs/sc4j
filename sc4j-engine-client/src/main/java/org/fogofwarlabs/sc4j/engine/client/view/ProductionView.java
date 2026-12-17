package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the production queue of one unit ({@link UnitFacets#PRODUCTION}): capacity, entries, progress of the front entry and why it waits. The
 * facet is present for an owned unit with a queue.
 */
public interface ProductionView extends UnitFacet {
    /**
     * @return how many entries the queue holds at most
     */
    int getQueueCapacity();

    /**
     * @return how many entries the queue holds
     */
    int getQueueLength();

    /**
     * Returns the unit type of a queue entry; slot {@code 0} is the entry in progress.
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
     * Returns why the front entry waits: the verdict of the capacity it waits for, or {@link ActionVerdict#ALLOWED} if it does not wait.
     *
     * @return the verdict
     */
    @NotNull ActionVerdict getWaitingVerdict();
}
