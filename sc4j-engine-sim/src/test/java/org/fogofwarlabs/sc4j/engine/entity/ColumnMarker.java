package org.fogofwarlabs.sc4j.engine.entity;

import org.fogofwarlabs.sc4j.engine.state.StateHash;
import org.fogofwarlabs.sc4j.engine.state.StateScope;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.jetbrains.annotations.NotNull;

/**
 * The entity of a test kind whose state is its columns; it adds nothing to the state hash and the snapshot.
 */
public final class ColumnMarker extends Entity {
    /**
     * Creates a {@link ColumnMarker} instance for one pool slot.
     *
     * @param index the entity index in its pool
     */
    public ColumnMarker(int index) {
        super(index);
    }

    @Override
    public void contributeStateHash(@NotNull StateHash hash, @NotNull StateScope scope) {
    }

    @Override
    public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
    }

    @Override
    public void readSnapshot(@NotNull StateSnapshotReader reader) {
    }
}
