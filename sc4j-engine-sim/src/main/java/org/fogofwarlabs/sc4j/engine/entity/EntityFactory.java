package org.fogofwarlabs.sc4j.engine.entity;

import org.jetbrains.annotations.NotNull;

/**
 * Creates the entity object of one pool slot. A pool calls it once per slot, in ascending index order, when it creates the slot, and once for
 * its scratch slot ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#acquireScratch()}) before the first slot.
 *
 * @param <E> the entity type
 */
@FunctionalInterface
public interface EntityFactory<E extends Entity> {
    /**
     * Creates the entity object of a slot.
     *
     * @param index the entity index, from the pool's index base up to the base plus the capacity minus one, or {@code 0} for the scratch slot
     * @return the created entity, whose {@link Entity#getIndex()} is {@code index}
     */
    @NotNull E create(int index);
}
