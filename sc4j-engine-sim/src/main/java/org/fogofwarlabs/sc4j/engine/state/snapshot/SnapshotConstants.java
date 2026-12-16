package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Holds the constant arrays that a capture keeps by reference ({@link StateSnapshotWriter#writeConstantBytes}) in the order they were written.
 * <p>
 * The values of the capture hold an entry for each array: the array length and the index of the array in this table, {@link #ENTRY_SIZE} bytes
 * in all, at the offset the table records. The inline form of the values ({@link #toInlineArray}) holds the array length and the bytes instead,
 * as {@link StateSnapshotWriter#writeBytes} writes them.
 */
final class SnapshotConstants {
    /**
     * The size of the entry of an array in the values: the array length and the index.
     */
    static final int ENTRY_SIZE = 2 * Integer.BYTES;

    /**
     * The first capacity of the table.
     */
    private static final int INITIAL_CAPACITY = 4;

    private byte @NotNull [] @Nullable [] arrays;
    private int @NotNull [] offsets;
    private int count;

    /**
     * Creates an empty {@link SnapshotConstants} instance.
     */
    SnapshotConstants() {
        this.arrays  = new byte[INITIAL_CAPACITY][];
        this.offsets = new int[INITIAL_CAPACITY];
        this.count   = 0;
    }

    /**
     * @return the number of arrays
     */
    int getCount() {
        return this.count;
    }

    /**
     * @param index the index of the array, below {@link #getCount()}
     * @return the array, not copied
     */
    byte @NotNull [] get(int index) {
        return this.arrays[index];
    }

    /**
     * @param index the index of the array, below {@link #getCount()}
     * @return the offset of the array's entry in the values
     */
    int getOffset(int index) {
        return this.offsets[index];
    }


    /**
     * Adds an array whose entry is at an offset after the entries of the arrays added before.
     *
     * @param array  the array, kept by reference
     * @param offset the offset of its entry in the values
     * @return the index of the array
     */
    int add(byte @NotNull [] array, int offset) {
        int index = this.count;

        if (index == this.arrays.length) {
            this.arrays  = Arrays.copyOf(this.arrays, index * 2);
            this.offsets = Arrays.copyOf(this.offsets, index * 2);
        }

        this.arrays[index]  = array;
        this.offsets[index] = offset;
        this.count++;

        return index;
    }

    /**
     * Replaces the arrays of this table with those of another table, for values copied whole from the values of that table.
     *
     * @param source the table of the copied values
     */
    void copy(@NotNull SnapshotConstants source) {
        this.clear();

        if (source.count > this.arrays.length) {
            this.arrays  = new byte[source.arrays.length][];
            this.offsets = new int[source.arrays.length];
        }

        System.arraycopy(source.arrays, 0, this.arrays, 0, source.count);
        System.arraycopy(source.offsets, 0, this.offsets, 0, source.count);

        this.count = source.count;
    }

    /**
     * Removes every array.
     */
    void clear() {
        Arrays.fill(this.arrays, 0, this.count, null);

        this.count = 0;
    }

    /**
     * Creates the inline form of a range of the values: each entry in the range is replaced by the array length and the array bytes.
     *
     * @param values the values
     * @param from   the offset of the first byte of the range
     * @param to     the offset past the last byte of the range
     * @return the created array
     */
    byte @NotNull [] toInlineArray(byte @NotNull [] values, int from, int to) {
        byte[] inline = new byte[this.getInlineLength(from, to)];

        this.writeInline(values, from, to, inline, 0);

        return inline;
    }

    /**
     * Returns the length of the inline form of a range of the values ({@link #toInlineArray}).
     *
     * @param from the offset of the first byte of the range
     * @param to   the offset past the last byte of the range
     * @return the length in bytes
     */
    int getInlineLength(int from, int to) {
        int length = to - from;

        for (int index = 0; index < this.count; index++) {
            if (this.offsets[index] >= from && this.offsets[index] < to) {
                length += this.arrays[index].length - Integer.BYTES;
            }
        }

        return length;
    }

    /**
     * Writes the inline form of a range of the values ({@link #toInlineArray}) into an array.
     *
     * @param values the values
     * @param from   the offset of the first byte of the range
     * @param to     the offset past the last byte of the range
     * @param target the array the inline form is written into
     * @param offset the index of the first byte written
     * @return the index past the last byte written
     */
    int writeInline(byte @NotNull [] values, int from, int to, byte @NotNull [] target, int offset) {
        int position = from;
        int written = offset;

        for (int index = 0; index < this.count; index++) {
            int entry = this.offsets[index];

            if (entry < from || entry >= to) {
                continue;
            }

            byte[] array = this.arrays[index];
            int head = entry + Integer.BYTES - position;

            // The values up to the entry and the array length, then the array bytes in place of the index.
            System.arraycopy(values, position, target, written, head);
            System.arraycopy(array, 0, target, written + head, array.length);

            written += head + array.length;
            position = entry + ENTRY_SIZE;
        }

        System.arraycopy(values, position, target, written, to - position);

        return written + to - position;
    }
}
