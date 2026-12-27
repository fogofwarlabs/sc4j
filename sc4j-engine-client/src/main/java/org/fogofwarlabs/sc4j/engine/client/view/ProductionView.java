package org.fogofwarlabs.sc4j.engine.client.view;

import org.fogofwarlabs.sc4j.engine.action.ActionVerdict;
import org.fogofwarlabs.sc4j.engine.production.QueueEntry;
import org.jetbrains.annotations.NotNull;

import java.util.List;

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
     * Returns the entries of the queue, front to back; the entry in progress first. The list is valid until the queue changes.
     *
     * @return the entries, empty if the queue is
     */
    @NotNull List<@NotNull QueueEntry> getQueueEntries();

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
