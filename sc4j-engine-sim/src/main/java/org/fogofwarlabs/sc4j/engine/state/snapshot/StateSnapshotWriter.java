package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.entity.EntityRef;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Objects;

/**
 * Writes the values of a state snapshot in memory, for the {@link SnapshotContributor}s of one game ({@link StateSnapshot#capture}).
 * <p>
 * Encoding (big-endian): an {@code int} in four bytes, a {@code long} in eight, a {@code short} in two, a {@code float} as its raw IEEE 754 bits
 * in four bytes ({@link Float#floatToRawIntBits}), a {@code boolean} in one byte ({@code 1} or {@code 0}); an array as its length (four bytes)
 * and its values, a byte range ({@link #writeByteRange}) as its values only; whether an optional part exists as a {@code boolean} in front of
 * the part ({@link #writePresence}). References are written as plain values: an entity reference in its {@code long} form
 * ({@link EntityRef#encode()}), an entity as its slot index ({@code 0} for none), a content type as its index in the content of the game
 * ({@link TypeRegistry#NO_INDEX} for none), a player as its slot index ({@link #NO_PLAYER} for none).
 * <p>
 * The writer reuses one growable array across captures. A game writes each contributor as one part ({@link #writePart}). The frame writer of a
 * {@link StateSnapshotBuffer} writes the frame of the capture, the values outside every part, and records where each part goes in the buffer's
 * part table ({@link SnapshotPartTable}); the buffer writes each part into a writer of its own and copies a part whose revision did not change
 * from the reference capture ({@link SnapshotContributor#getSnapshotRevision()}). The frame and the parts in their order hold the values a single
 * writer would write.
 * <p>
 * A writer of a {@link StateSnapshotBuffer} keeps the constant arrays ({@link #writeConstantBytes}) by reference instead of copying their bytes.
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
     * The first capacity of the reserved positions of a part.
     */
    private static final int INITIAL_RESERVED_CAPACITY = 4;

    private static final @NotNull VarHandle SHORTS = MethodHandles.byteArrayViewVarHandle(short[].class, ByteOrder.BIG_ENDIAN);
    private static final @NotNull VarHandle INTS = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.BIG_ENDIAN);
    private static final @NotNull VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.BIG_ENDIAN);

    /**
     * Creates a {@link StateSnapshotWriter} instance with no values that writes the frame of a capture: it records each part at its place in a
     * part table ({@link #writePart}) instead of writing it; {@link #reset} sets the content of the game it writes.
     *
     * @param constants the table that keeps the constant arrays by reference
     * @param partTable the table the parts are recorded in
     * @return the created {@link StateSnapshotWriter} instance
     */
    static @NotNull StateSnapshotWriter createFrameWriter(@NotNull SnapshotConstants constants, @NotNull SnapshotPartTable partTable) {
        return new StateSnapshotWriter(constants, partTable);
    }

    private final @Nullable SnapshotConstants constants;
    private final @NotNull SnapshotPartPlacement placement;

    private byte @NotNull [] values;
    private int length;

    private @Nullable TypeResolver types;

    private int partDepth;
    private int @NotNull [] reservedPositions;
    private int reservedCount;

    /**
     * Creates a {@link StateSnapshotWriter} instance with no values that writes the bytes of the constant arrays and every part in place;
     * {@link #reset} sets the content of the game it writes.
     */
    StateSnapshotWriter() {
        this(null, StateSnapshotWriter::writePartInPlace);
    }

    /**
     * Creates a {@link StateSnapshotWriter} instance with no values that writes every part in place; {@link #reset} sets the content of the game
     * it writes.
     *
     * @param constants the table that keeps the constant arrays by reference, or {@code null} to write their bytes
     */
    StateSnapshotWriter(@Nullable SnapshotConstants constants) {
        this(constants, StateSnapshotWriter::writePartInPlace);
    }

    /**
     * Creates a {@link StateSnapshotWriter} instance with no values; {@link #reset} sets the content of the game it writes.
     */
    private StateSnapshotWriter(@Nullable SnapshotConstants constants, @NotNull SnapshotPartPlacement placement) {
        this.constants = constants;
        this.placement = placement;

        this.values = new byte[INITIAL_CAPACITY];
        this.length = 0;

        this.types = null;

        this.partDepth         = 0;
        this.reservedPositions = new int[INITIAL_RESERVED_CAPACITY];
        this.reservedCount     = 0;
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
     * @return the table that keeps the constant arrays by reference, or {@code null} if the writer writes their bytes
     */
    @Nullable SnapshotConstants findConstants() {
        return this.constants;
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
     * Writes a {@code float} value as its raw IEEE 754 bits, so every NaN payload and both zeros read back as written.
     *
     * @param value the value
     */
    public void writeFloat(float value) {
        this.writeInt(Float.floatToRawIntBits(value));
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
     * Writes an {@code int} value whose value is set later ({@link #setReservedInt}), such as the count of values written after it. The value
     * is set within the part that reserved it, or outside every part until the next part starts.
     *
     * @return the position of the value, for {@link #setReservedInt}
     */
    public int reserveInt() {
        int offset = this.reserve(Integer.BYTES);

        INTS.set(this.values, offset, 0);

        if (this.reservedCount == this.reservedPositions.length) {
            this.reservedPositions = Arrays.copyOf(this.reservedPositions, this.reservedCount * 2);
        }

        this.reservedPositions[this.reservedCount] = offset;
        this.reservedCount++;

        return offset;
    }

    /**
     * Sets an {@code int} value written by {@link #reserveInt} within the same part ({@link #writePart}), or outside every part before the next
     * part starts.
     *
     * @param position the position {@link #reserveInt} returned
     * @param value    the value
     * @throws IllegalArgumentException if the position is no position {@link #reserveInt} returned within the same part
     */
    public void setReservedInt(int position, int value) {
        int index = this.reservedCount - 1;

        while (index >= 0 && this.reservedPositions[index] != position) {
            index--;
        }

        if (index < 0) {
            throw Exceptions.newIllegalArgumentException("The snapshot writer reserved no value at {0} in the current part.", position);
        }

        INTS.set(this.values, position, value);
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
     * Writes the length and every value of a {@code float} array, in index order, each as its raw IEEE 754 bits.
     *
     * @param values the values
     */
    public void writeFloats(float @NotNull [] values) {
        this.writeInt(values.length);

        int offset = this.reserve(Math.multiplyExact(values.length, Float.BYTES));
        byte[] target = this.values;

        for (int index = 0; index < values.length; index++) {
            INTS.set(target, offset + index * Float.BYTES, Float.floatToRawIntBits(values[index]));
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
     * Writes a range of a {@code byte} array without its length, for values whose length the reader knows
     * ({@link StateSnapshotReader#readByteRange}).
     *
     * @param values the array that holds the values
     * @param offset the index of the first value
     * @param length the number of values
     * @throws IndexOutOfBoundsException if the range is not inside the array
     */
    public void writeByteRange(byte @NotNull [] values, int offset, int length) {
        Objects.checkFromIndexSize(offset, length, values.length);

        int target = this.reserve(length);

        System.arraycopy(values, offset, this.values, target, length);
    }

    /**
     * Writes a {@code byte} array that does not change while a snapshot holds it, read back by {@link StateSnapshotReader#readConstantBytes}.
     * A writer of a {@link StateSnapshotBuffer} keeps the array by reference and writes its length and its index in the capture; any other
     * writer writes it as {@link #writeBytes} does, as does the snapshot a buffer creates ({@link StateSnapshotBuffer#toSnapshot()}).
     *
     * @param values the values, which no one changes afterwards
     */
    public void writeConstantBytes(byte @NotNull [] values) {
        SnapshotConstants table = this.constants;

        if (table == null) {
            this.writeBytes(values);

            return;
        }

        int offset = this.reserve(SnapshotConstants.ENTRY_SIZE);

        INTS.set(this.values, offset, values.length);
        INTS.set(this.values, offset + Integer.BYTES, table.add(values, offset));
    }

    /**
     * Writes whether an optional part of the state exists as a {@code boolean} value in front of the part's values
     * ({@link StateSnapshotReader#readPresence}).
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
     * @throws IllegalStateException    if the writer names no content of a game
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
     * Writes a contributor of the game as one part of the capture, with the values of its {@link SnapshotContributor#writeSnapshot}, read back
     * by {@link StateSnapshotReader#readPart}. The frame writer of a {@link StateSnapshotBuffer} records the part and its revision at this place
     * instead, and the buffer writes the part's values on its own ({@link StateSnapshotBuffer#capture}) once the game wrote every value outside
     * its parts, so a part's {@link SnapshotContributor#writeSnapshot} changes no value written outside the parts. A part written from inside
     * another part is written in place.
     *
     * @param part the contributor
     */
    public void writePart(@NotNull SnapshotContributor part) {
        if (this.partDepth > 0) {
            part.writeSnapshot(this);

            return;
        }

        this.reservedCount = 0;

        this.placement.placePart(this, part);
    }

    /**
     * Writes a part outside every other part in place: the values of its {@link SnapshotContributor#writeSnapshot}, in which a part written
     * from inside the part is written in place too.
     */
    private void writePartInPlace(@NotNull SnapshotContributor part) {
        this.partDepth++;

        try {
            part.writeSnapshot(this);
        } finally {
            this.partDepth--;
        }

        this.reservedCount = 0;
    }

    /**
     * @return the values written so far, copied
     */
    byte @NotNull [] toByteArray() {
        return Arrays.copyOf(this.values, this.length);
    }

    /**
     * Discards the values, the constant arrays and the reserved positions written so far and keeps the allocated value and reserved position
     * arrays, for the values of a whole capture or of its frame; the buffer of a frame writer clears its part table itself.
     *
     * @param types the content of the game the next values are written from
     */
    void reset(@NotNull TypeResolver types) {
        this.clear(types);

        this.partDepth = 0;
    }

    /**
     * Discards the values, the constant arrays and the reserved positions written so far and keeps the allocated value and reserved position
     * arrays, for the values of one part ({@link StateSnapshotBuffer#capture}): a part the next values write is written in place.
     *
     * @param types the content of the game the next values are written from
     */
    void resetPart(@NotNull TypeResolver types) {
        this.clear(types);

        this.partDepth = 1;
    }

    /**
     * Writes the values of one part that another writer holds, with its constant arrays when the writers keep them by reference, into this
     * writer just reset for a part ({@link #resetPart}).
     *
     * @param source the writer of the part in an earlier capture
     * @throws IllegalArgumentException if only one of the writers keeps the constant arrays by reference
     * @throws IllegalStateException    if this writer holds values
     */
    void copyPart(@NotNull StateSnapshotWriter source) {
        SnapshotConstants table = this.constants;
        SnapshotConstants sourceTable = source.constants;

        if ((table == null) != (sourceTable == null)) {
            throw Exceptions.newIllegalArgumentException("Only one of the snapshot writers keeps the constant arrays by reference.");
        }

        if (this.length != 0) {
            throw Exceptions.newIllegalStateException("The snapshot writer holds {0} bytes before the copy of a part.", this.length);
        }

        int offset = this.reserve(source.length);

        System.arraycopy(source.values, 0, this.values, offset, source.length);

        if (table != null && sourceTable != null) {
            table.copy(sourceTable);
        }
    }

    /**
     * Discards the values, the constant arrays and the reserved positions written so far and keeps the allocated value and reserved position
     * arrays.
     */
    private void clear(@NotNull TypeResolver types) {
        this.length = 0;

        this.types = types;

        if (this.constants != null) {
            this.constants.clear();
        }

        this.reservedCount = 0;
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
