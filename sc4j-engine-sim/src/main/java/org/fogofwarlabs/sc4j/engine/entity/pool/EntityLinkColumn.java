package org.fogofwarlabs.sc4j.engine.entity.pool;

import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.jetbrains.annotations.NotNull;

/**
 * Represents a pool column whose values name entities of the pool of a target kind: a reference column ({@link EntityRefColumn}) or an entity
 * index column ({@link EntityIndexColumn}).
 * <p>
 * {@link org.fogofwarlabs.sc4j.engine.game.Game#create} rejects a link column whose target pool has a later scope than the column
 * ({@link org.fogofwarlabs.sc4j.engine.state.StateScope}): its values would carry the target pool's machine-dependent indices into the hashes
 * that leave that pool out.
 */
public interface EntityLinkColumn {
    /**
     * @return the kind of the entities the values name
     */
    @NotNull EntityKind<?> getTarget();
}
