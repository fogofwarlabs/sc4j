package org.fogofwarlabs.sc4j.engine.entity;

import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;

/**
 * Represents one slot of an entity pool. The index is fixed for the lifetime of the pool; the pool decides whether the
 * slot is in use and which generation it has.
 * <p>
 * A subclass holds the engine fields of one entity kind as plain fields. Mods that pool their own kinds (paths, orders,
 * effects) extend this class too. The pool never touches the fields: the system that allocates an entity initializes
 * them, and a reused slot keeps the values of its previous use until then.
 * <p>
 * The state snapshot of the pool holds every slot, free or not: a subclass writes all its fields, those of a free slot too, whose values a
 * later allocation may still read.
 */
public abstract class Entity implements StateHashContributor, SnapshotContributor {
    private final int index;

    /**
     * Creates an {@link Entity} instance for one pool slot.
     *
     * @param index the entity index in its pool, from the pool's index base up to the base plus the capacity minus one, or {@code 0} for a scratch entity
     */
    protected Entity(int index) {
        this.index = index;
    }

    /**
     * Returns the entity index in its pool, from the pool's index base ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#getIndexBase()})
     * up to the base plus the capacity minus one. {@code 0} names no slot of a one-based pool and is the index of its scratch entity
     * ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#acquireScratch()}).
     *
     * @return the entity index in its pool
     */
    public final int getIndex() {
        return this.index;
    }
}
