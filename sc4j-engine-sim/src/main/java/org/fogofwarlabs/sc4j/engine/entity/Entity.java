package org.fogofwarlabs.sc4j.engine.entity;

import org.fogofwarlabs.sc4j.engine.state.StateHashContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;

/**
 * Represents one slot of an entity pool. The index is fixed for the lifetime of the pool; the pool tracks whether the slot is in use and its
 * generation.
 * <p>
 * A subclass holds the fields of one entity kind. The pool never writes them: the allocating system initializes them, and a reused slot keeps
 * the values of its previous use until then. The snapshot of a pool holds every slot, so a subclass writes all its fields, also for a free slot.
 * <p>
 * Each class answers {@link SnapshotContributor#canCaptureConcurrently()} for the fields it writes: a subclass whose
 * {@link SnapshotContributor#writeSnapshot} reads further state combines the answer of its superclass with its own, and answers {@code false}
 * for state that other parts read or change.
 */
public abstract class Entity implements StateHashContributor, SnapshotContributor {
    private final int index;

    /**
     * Creates an {@link Entity} instance for one pool slot.
     *
     * @param index the entity index in its pool, within the pool's index range, or {@code 0} for a scratch entity
     */
    protected Entity(int index) {
        this.index = index;
    }

    /**
     * Returns the entity index in its pool, from the pool's index base ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#getIndexBase()})
     * up to the base plus the capacity minus one. In a one-based pool, {@code 0} is the index of the scratch entity
     * ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#acquireScratch()}).
     *
     * @return the entity index in its pool
     */
    public final int getIndex() {
        return this.index;
    }
}
