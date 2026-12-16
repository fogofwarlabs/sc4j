package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.jetbrains.annotations.NotNull;

/**
 * Places a part that a {@link StateSnapshotWriter} writes outside every other part ({@link StateSnapshotWriter#writePart}): a plain writer
 * writes the part's values in place, the frame writer of a {@link StateSnapshotBuffer} records the part in the buffer's part table
 * ({@link SnapshotPartTable}).
 */
@FunctionalInterface
interface SnapshotPartPlacement {
    /**
     * Places a part at the current end of a writer's values.
     *
     * @param writer the writer the part is written from
     * @param part   the part
     */
    void placePart(@NotNull StateSnapshotWriter writer, @NotNull SnapshotContributor part);
}
