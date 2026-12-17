package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Holds the parts the frame of a capture names ({@link StateSnapshotWriter#writePart}) in their order: each part with its revision when it was
 * recorded and the offset in the frame at which its values go. A {@link StateSnapshotBuffer} owns the table, clears it before each capture and
 * its frame writer places each part in it.
 */
final class SnapshotPartTable implements SnapshotPartPlacement {
    /**
     * The first capacity of the table.
     */
    private static final int INITIAL_CAPACITY = 32;

    private @Nullable SnapshotContributor @NotNull [] parts;
    private long @NotNull [] revisions;
    private int @NotNull [] offsets;
    private int count;

    /**
     * Creates an empty {@link SnapshotPartTable} instance.
     */
    SnapshotPartTable() {
        this.parts     = new SnapshotContributor[INITIAL_CAPACITY];
        this.revisions = new long[INITIAL_CAPACITY];
        this.offsets   = new int[INITIAL_CAPACITY];
        this.count     = 0;
    }

    /**
     * @return the number of recorded parts
     */
    int getCount() {
        return this.count;
    }

    /**
     * Returns a recorded part.
     *
     * @param index the index of the part, below {@link #getCount()}
     * @return the part
     * @throws IndexOutOfBoundsException if the index is not below {@link #getCount()}
     */
    @NotNull SnapshotContributor getPart(int index) {
        SnapshotContributor part = index < this.count ? this.parts[index] : null;

        if (part == null) {
            throw Exceptions.newIndexOutOfBoundsException("The snapshot part table holds no part {0} of {1}.", index, this.count);
        }

        return part;
    }

    /**
     * @param index the index of the part, below {@link #getCount()}
     * @return the revision of the recorded part when it was recorded
     */
    long getRevision(int index) {
        return this.revisions[index];
    }

    /**
     * @param index the index of the part, below {@link #getCount()}
     * @return the offset in the frame at which the values of the recorded part go
     */
    int getOffset(int index) {
        return this.offsets[index];
    }


    /**
     * Places a part at the current end of a writer's values: records the part, its revision and the writer's length as the offset of its values.
     *
     * @param writer the writer the part is written from
     * @param part   the part
     */
    @Override
    public void placePart(@NotNull StateSnapshotWriter writer, @NotNull SnapshotContributor part) {
        this.add(part, part.getSnapshotRevision(), writer.getLength());
    }

    /**
     * Records a part after the parts recorded so far, growing the table if needed.
     *
     * @param part     the part
     * @param revision the revision of the part
     * @param offset   the offset in the frame at which the values of the part go
     */
    void add(@NotNull SnapshotContributor part, long revision, int offset) {
        int index = this.count;

        if (index == this.parts.length) {
            int capacity = Math.max(INITIAL_CAPACITY, index * 2);

            this.parts     = Arrays.copyOf(this.parts, capacity);
            this.revisions = Arrays.copyOf(this.revisions, capacity);
            this.offsets   = Arrays.copyOf(this.offsets, capacity);
        }

        this.parts[index]     = part;
        this.revisions[index] = revision;
        this.offsets[index]   = offset;
        this.count++;
    }

    /**
     * Discards the recorded parts and keeps the arrays.
     */
    void clear() {
        Arrays.fill(this.parts, 0, this.count, null);

        this.count = 0;
    }
}
