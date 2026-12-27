package org.fogofwarlabs.sc4j.engine.production;

import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.jetbrains.annotations.NotNull;

/**
 * Reads one entry of a producer's production queue ({@link ProductionSystem#getQueueEntries}): the unit type it makes and what it is aimed at.
 * The production system owns the entries and changes them ({@link ProductionSystem#enqueue}, {@link ProductionSystem#cancelTraining},
 * {@link ProductionSystem#moveQueueEntry}); a reader keeps an entry only until the producer's queue changes. An implementation that tells an
 * entry that left the queue throws {@link IllegalStateException} from its reads.
 */
public interface QueueEntry {
    /**
     * @return the producing unit whose queue holds the entry
     */
    @NotNull Unit getProducer();

    /**
     * @return the queue slot of the entry, {@code 0} for the entry in progress
     */
    int getSlot();

    /**
     * @return the unit type the entry makes
     */
    @NotNull UnitType getType();

    /**
     * @return what the entry is aimed at, such as a site for the made unit, {@link OrderTarget#NONE} if nothing
     */
    @NotNull OrderTarget getTarget();
}
