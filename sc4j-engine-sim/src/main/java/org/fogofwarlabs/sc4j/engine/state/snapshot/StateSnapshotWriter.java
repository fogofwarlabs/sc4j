package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Writes the values of a state snapshot in memory, for the {@link SnapshotContributor}s of one game ({@link StateSnapshot#capture}).
 * <p>
 * Encoding (big-endian): an {@code int} in four bytes, a {@code long} in eight, a {@code short} in two, a {@code boolean} in one byte ({@code 1}
 * or {@code 0}); an array as its length (four bytes) and its values; whether an optional part exists as a {@code boolean} in front of the part
 * ({@link #writePresence}). References are written as plain values: an entity reference in its {@code long} form
 * ({@link org.fogofwarlabs.sc4j.engine.entity.EntityRef#encode()}), an entity as its slot index ({@code 0} for none), a content type as its index
 * in the content of the game ({@link TypeRegistry#NO_INDEX} for none), a player as its slot index ({@link #NO_PLAYER} for none).
 * <p>
 * The writer keeps one growable array that every capture reuses, and writes arrays of values in bulk. A game writes each of its contributors as
 * one part ({@link #writePart}): the writer notes where each part starts and ends, tells the capture's {@link SnapshotPartListener} about it, and
 * copies the bytes of a part whose revision did not change from the reference capture instead of letting the part write them again
 * ({@link SnapshotContributor#getSnapshotRevision()}).
 */
public final class StateSnapshotWriter {
    /**
     * The value written for a missing player.
     */
    public static final int NO_PLAYER = -1;

    /**
     * The first capacity of the value array, in bytes.
     */
    private static final int INITIAL_CAPACITY = 256;
    /**
     * The first capacity of the part table.
     */
    private static final int INITIAL_PART_CAPACITY = 32;

    private static final @NotNull VarHandle SHORTS = MethodHandles.byteArrayViewVarHandle(short[].class, ByteOrder.BIG_ENDIAN);
    private static final @NotNull VarHandle INTS = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.BIG_ENDIAN);
    private static final @NotNull VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.BIG_ENDIAN);

    private byte @NotNull [] values;
    private int length;

    private @Nullable TypeResolver types;
    private @Nullable StateSnapshotWriter reference;
    private @Nullable SnapshotPartListener listener;

    private @Nullable SnapshotContributor @NotNull [] parts;
    private long @NotNull [] partRevisions;
    private int @NotNull [] partOffsets;
    private int @NotNull [] partLengths;
    private int partCount;
    private int partDepth;

    /**
     * Creates a {@link StateSnapshotWriter} instance with no values; {@link #reset} names the content of the game it writes. Only the engine's
     * snapshot and record classes create writers.
     */
    StateSnapshotWriter() {
        this.values = new byte[INITIAL_CAPACITY];
        this.length = 0;

        this.types     = null;
        this.reference = null;
        this.listener  = null;

        this.parts         = new SnapshotContributor[INITIAL_PART_CAPACITY];
        this.partRevisions = new long[INITIAL_PART_CAPACITY];
        this.partOffsets   = new int[INITIAL_PART_CAPACITY];
        this.partLengths   = new int[INITIAL_PART_CAPACITY];
        this.partCount     = 0;
        this.partDepth     = 0;
    }

    /**
     * Writes an {@code int} value.
     *
     * @param value the value
     */
    public void writeInt(int value) {
        int offset = this.reserve(Integer.BYTES);

        INTS.set(this.values, offset, value);
    }

    /**
     * Writes a {@code long} value.
     *
     * @param value the value
     */
    public void writeLong(long value) {
        int offset = this.reserve(Long.BYTES);

        LONGS.set(this.values, offset, value);
    }

    /**
     * Writes a {@code boolean} value.
     *
     * @param value the value
     */
    public void writeBoolean(boolean value) {
        int offset = this.reserve(Byte.BYTES);

        this.values[offset] = (byte) (value ? 1 : 0);
    }

    /**
     * Writes the length and every value of an {@code int} array, in index order.
     *
     * @param values the values
     */
    public void writeInts(int @NotNull [] values) {
        this.writeInt(values.length);

        int offset = this.reserve(Math.multiplyExact(values.length, Integer.BYTES));
        byte[] target = this.values;

        for (int index = 0; index < values.length; index++) {
            INTS.set(target, offset + index * Integer.BYTES, values[index]);
        }
    }

    /**
     * Writes the length and every value of a {@code long} array, in index order.
     *
     * @param values the values
     */
    public void writeLongs(long @NotNull [] values) {
        this.writeInt(values.length);

        int offset = this.reserve(Math.multiplyExact(values.length, Long.BYTES));
        byte[] target = this.values;

        for (int index = 0; index < values.length; index++) {
            LONGS.set(target, offset + index * Long.BYTES, values[index]);
        }
    }

    /**
     * Writes the length and every value of a {@code boolean} array, in index order.
     *
     * @param values the values
     */
    public void writeBooleans(boolean @NotNull [] values) {
        this.writeInt(values.length);

        int offset = this.reserve(values.length);
        byte[] target = this.values;

        for (int index = 0; index < values.length; index++) {
            target[offset + index] = (byte) (values[index] ? 1 : 0);
        }
    }

    /**
     * Writes the length and every value of a {@code short} array, in index order.
     *
     * @param values the values
     */
    public void writeShorts(short @NotNull [] values) {
        this.writeInt(values.length);

        int offset = this.reserve(Math.multiplyExact(values.length, Short.BYTES));
        byte[] target = this.values;

        for (int index = 0; index < values.length; index++) {
            SHORTS.set(target, offset + index * Short.BYTES, values[index]);
        }
    }

    /**
     * Writes the length and every value of a {@code byte} array, in index order.
     *
     * @param values the values
     */
    public void writeBytes(byte @NotNull [] values) {
        this.writeInt(values.length);

        int offset = this.reserve(values.length);

        System.arraycopy(values, 0, this.values, offset, values.length);
    }

    /**
     * Writes whether an optional part of the state exists, in front of the part's values, as a {@code boolean} value. The reader of a part that
     * the game decides checks it against its own part ({@link StateSnapshotReader#readPresence}); the reader of a value that the snapshot
     * decides reads it with {@link StateSnapshotReader#readBoolean}.
     *
     * @param part the part, or {@code null} if it does not exist
     * @return {@code true} if the part exists and the caller writes its values next, {@code false} otherwise
     */
    @Contract("null -> false; !null -> true")
    public boolean writePresence(@Nullable Object part) {
        boolean present = part != null;

        this.writeBoolean(present);

        return present;
    }

    /**
     * Writes a reference to a content type as its index in the content of the game.
     *
     * @param type the type, or {@code null} for none
     * @throws IllegalArgumentException if the type is not registered in the content of the game
     */
    public void writeType(@Nullable ContentType type) {
        TypeResolver resolver = this.types;

        if (resolver == null) {
            throw Exceptions.newIllegalStateException("The snapshot writer names no content.");
        }

        this.writeInt(resolver.requireIndex(type));
    }

    /**
     * Writes a reference to a player as its slot index.
     *
     * @param player the player, or {@code null} for none
     */
    public void writePlayer(@Nullable Player player) {
        this.writeInt(player != null ? player.getIndex() : NO_PLAYER);
    }

    /**
     * Writes a contributor of the game as one part of the capture, the same values as its {@link SnapshotContributor#writeSnapshot}. The writer
     * notes the part's place in the part table of the capture and tells the capture's listener when the part starts and how many bytes it wrote.
     * A part with a tracked revision ({@link SnapshotContributor#getSnapshotRevision()}) that the reference capture holds at the same place with
     * the same revision is copied from there instead of written again. A part written from inside another part is written as it is, inside the
     * enclosing part.
     *
     * @param part the contributor
     */
    public void writePart(@NotNull SnapshotContributor part) {
        if (this.partDepth > 0) {
            part.writeSnapshot(this);

            return;
        }

        int index = this.partCount;
        long revision = part.getSnapshotRevision();
        int offset = this.length;
        SnapshotPartListener partListener = this.listener;

        if (partListener != null) {
            partListener.onPartStarted(index, part);
        }

        boolean copied = this.copyPart(index, part, revision);

        if (!copied) {
            this.partDepth++;

            try {
                part.writeSnapshot(this);
            } finally {
                this.partDepth--;
            }
        }

        this.addPart(part, revision, offset);

        if (partListener != null) {
            partListener.onPartWritten(index, part, this.length - offset, copied);
        }
    }

    /**
     * @return the values written so far, copied
     */
    byte @NotNull [] toByteArray() {
        return Arrays.copyOf(this.values, this.length);
    }

    /**
     * @return the array that holds the values written so far from index {@code 0}, without copying; it may be longer than the values
     */
    byte @NotNull [] getBuffer() {
        return this.values;
    }

    /**
     * @return the number of bytes written so far
     */
    int getLength() {
        return this.length;
    }

    /**
     * Discards the values written so far and keeps the array for the next ones, which name the types of a content; no reference capture and no
     * listener.
     *
     * @param types the content of the game the next values are written from
     */
    void reset(@NotNull TypeResolver types) {
        this.reset(types, null, null);
    }

    /**
     * Discards the values and the part table written so far and keeps the arrays for the next ones, which name the types of a content.
     *
     * @param types     the content of the game the next values are written from
     * @param reference the writer of an earlier capture of the same game whose unchanged parts are copied, or {@code null} for none
     * @param listener  the listener of the parts, or {@code null} for none
     */
    void reset(@NotNull TypeResolver types, @Nullable StateSnapshotWriter reference, @Nullable SnapshotPartListener listener) {
        this.length = 0;

        this.types     = types;
        this.reference = reference != this ? reference : null;
        this.listener  = listener;

        Arrays.fill(this.parts, 0, this.partCount, null);

        this.partCount = 0;
        this.partDepth = 0;
    }

    /**
     * Copies a part from the reference capture if it holds the part at the same place with the same tracked revision.
     *
     * @return {@code true} if the part was copied, {@code false} if it is to be written
     */
    private boolean copyPart(int index, @NotNull SnapshotContributor part, long revision) {
        StateSnapshotWriter source = this.reference;

        if (revision == SnapshotContributor.UNTRACKED_REVISION || source == null || index >= source.partCount) {
            return false;
        }

        if (source.parts[index] != part || source.partRevisions[index] != revision) {
            return false;
        }

        int partLength = source.partLengths[index];
        int offset = this.reserve(partLength);

        System.arraycopy(source.values, source.partOffsets[index], this.values, offset, partLength);

        return true;
    }

    /**
     * Adds a written part to the part table.
     */
    private void addPart(@NotNull SnapshotContributor part, long revision, int offset) {
        int index = this.partCount;

        if (index == this.parts.length) {
            int capacity = index * 2;

            this.parts         = Arrays.copyOf(this.parts, capacity);
            this.partRevisions = Arrays.copyOf(this.partRevisions, capacity);
            this.partOffsets   = Arrays.copyOf(this.partOffsets, capacity);
            this.partLengths   = Arrays.copyOf(this.partLengths, capacity);
        }

        this.parts[index]         = part;
        this.partRevisions[index] = revision;
        this.partOffsets[index]   = offset;
        this.partLengths[index]   = this.length - offset;
        this.partCount++;
    }

    /**
     * Reserves room for a number of bytes after the values written so far, growing the array if needed.
     *
     * @return the offset of the reserved bytes
     */
    private int reserve(int count) {
        int offset = this.length;
        int end = Math.addExact(offset, count);

        if (end > this.values.length) {
            this.values = Arrays.copyOf(this.values, Math.max(end, this.values.length * 2));
        }

        this.length = end;

        return offset;
    }
}
