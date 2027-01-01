package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentKind;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Objects;

/**
 * Reads the values of a state snapshot back into one game for its {@link SnapshotContributor}s, in the encoding of {@link StateSnapshotWriter}.
 * References are read back as the content types ({@link #getTypes()}) and players of the reading game.
 * <p>
 * Every read is checked: an array must have the length of its target, a count must fit in the bytes left ({@link #readCount}), a reference must
 * name an object of the game, and an optional part must exist on both sides. A failed check or an early end throws an {@link IOException}.
 * <p>
 * The reader reads in place from its array and can be reused ({@link #reset}). A reader of a capture of a {@link StateSnapshotBuffer}
 * ({@link #createCaptureReader}) reads the frame of the capture and switches to the values of each part when the game reads it
 * ({@link #readPart}); each part must read exactly its own values.
 */
public final class StateSnapshotReader {
    private static final @NotNull VarHandle SHORTS = MethodHandles.byteArrayViewVarHandle(short[].class, ByteOrder.BIG_ENDIAN);
    private static final @NotNull VarHandle INTS = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.BIG_ENDIAN);
    private static final @NotNull VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.BIG_ENDIAN);

    /**
     * Which parts of the reading game match the parts a capture of a {@link StateSnapshotBuffer} recorded.
     */
    enum PartMatch {
        /**
         * The reading game is the captured game: a part matches only the recorded object.
         */
        SAME_OBJECTS {
            @Override
            boolean matches(@NotNull SnapshotContributor recorded, @NotNull SnapshotContributor read) {
                return recorded == read;
            }
        },
        /**
         * The reading game is another game of the same definition: a part matches a recorded part of the same class.
         */
        SAME_CLASSES {
            @Override
            boolean matches(@NotNull SnapshotContributor recorded, @NotNull SnapshotContributor read) {
                return recorded == read || recorded.getClass() == read.getClass();
            }
        };

        /**
         * Tests whether a part the game reads matches the part the capture recorded at the same place.
         *
         * @param recorded the recorded part
         * @param read     the part the game reads
         * @return {@code true} if the parts match, {@code false} otherwise
         */
        abstract boolean matches(@NotNull SnapshotContributor recorded, @NotNull SnapshotContributor read);
    }

    /**
     * The capture of a {@link StateSnapshotBuffer} a reader reads its parts from, with the rule that matches the parts of the reading game.
     */
    private static final class Capture {
        private final @NotNull StateSnapshotBuffer buffer;
        private final @NotNull PartMatch partMatch;

        /**
         * Creates a {@link Capture} instance.
         *
         * @param buffer    the buffer that holds the capture
         * @param partMatch which parts of the reading game match the recorded parts
         */
        private Capture(@NotNull StateSnapshotBuffer buffer, @NotNull PartMatch partMatch) {
            this.buffer    = buffer;
            this.partMatch = partMatch;
        }

        /**
         * @return the buffer that holds the capture
         */
        private @NotNull StateSnapshotBuffer getBuffer() {
            return this.buffer;
        }

        /**
         * @return which parts of the reading game match the recorded parts
         */
        private @NotNull PartMatch getPartMatch() {
            return this.partMatch;
        }
    }

    /**
     * Creates a {@link StateSnapshotReader} instance over the frame of a capture of a {@link StateSnapshotBuffer}, whose parts {@link #readPart}
     * reads from the writer of each part's index.
     *
     * @param types     the content of the game the capture is read into
     * @param players   the players of the game, by slot index
     * @param capture   the buffer that holds the capture
     * @param partMatch which parts of the game match the recorded parts
     * @return the created {@link StateSnapshotReader} instance
     */
    static @NotNull StateSnapshotReader createCaptureReader(@NotNull TypeResolver types, @NotNull List<@NotNull Player> players,
                                                            @NotNull StateSnapshotBuffer capture, @NotNull PartMatch partMatch) {
        StateSnapshotWriter frame = capture.getFrame();
        Capture parts = new Capture(capture, partMatch);

        return new StateSnapshotReader(types, players, frame.getBuffer(), 0, frame.getLength(), frame.findConstants(), parts);
    }

    private final @NotNull TypeResolver types;
    private final @NotNull List<@NotNull Player> players;

    private byte @NotNull [] values;
    private int position;
    private int limit;
    private @Nullable SnapshotConstants constants;

    private final @Nullable Capture capture;
    private int nextPart;
    private int partDepth;

    /**
     * Creates a {@link StateSnapshotReader} instance over the values of a snapshot.
     *
     * @param types   the content of the game the snapshot is read into
     * @param players the players of the game, by slot index
     * @param values  the array that holds the values of the snapshot from index {@code 0}
     * @param length  the number of bytes of the values
     */
    StateSnapshotReader(@NotNull TypeResolver types, @NotNull List<@NotNull Player> players, byte @NotNull [] values, int length) {
        this(types, players, values, 0, length);
    }

    /**
     * Creates a {@link StateSnapshotReader} instance over the values of a snapshot that start at an offset of an array.
     *
     * @param types   the content of the game the snapshot is read into
     * @param players the players of the game, by slot index
     * @param values  the array that holds the values of the snapshot
     * @param offset  the index of the first byte of the values
     * @param length  the number of bytes of the values
     */
    StateSnapshotReader(@NotNull TypeResolver types, @NotNull List<@NotNull Player> players, byte @NotNull [] values, int offset, int length) {
        this(types, players, values, offset, length, null);
    }

    /**
     * Creates a {@link StateSnapshotReader} instance over the values of a snapshot that start at an offset of an array and keep their constant
     * arrays in a table.
     *
     * @param types     the content of the game the snapshot is read into
     * @param players   the players of the game, by slot index
     * @param values    the array that holds the values of the snapshot
     * @param offset    the index of the first byte of the values
     * @param length    the number of bytes of the values
     * @param constants the table of the constant arrays the values name, or {@code null} if the values hold their bytes
     */
    StateSnapshotReader(@NotNull TypeResolver types, @NotNull List<@NotNull Player> players,
                        byte @NotNull [] values, int offset, int length,
                        @Nullable SnapshotConstants constants) {
        this(types, players, values, offset, length, constants, null);
    }

    /**
     * Creates a {@link StateSnapshotReader} instance over values that start at an offset of an array, of a capture of a buffer or not.
     */
    private StateSnapshotReader(@NotNull TypeResolver types, @NotNull List<@NotNull Player> players,
                                byte @NotNull [] values, int offset, int length,
                                @Nullable SnapshotConstants constants,
                                @Nullable Capture capture) {
        this.types   = types;
        this.players = players;

        this.values    = values;
        this.position  = offset;
        this.limit     = Math.addExact(offset, length);
        this.constants = constants;

        this.capture   = capture;
        this.nextPart  = 0;
        this.partDepth = 0;
    }

    /**
     * @return the content of the game the snapshot is read into, whose registries the type references name
     */
    public @NotNull TypeResolver getTypes() {
        return this.types;
    }

    /**
     * @return {@code true} if every value of the snapshot was read, every part of a capture of a buffer included, {@code false} otherwise
     */
    boolean isFinished() {
        Capture capture = this.capture;

        return this.position == this.limit && (capture == null || this.nextPart == capture.getBuffer().getPartTable().getCount());
    }

    /**
     * Reads a contributor of the game written as one part ({@link StateSnapshotWriter#writePart}) back with its
     * {@link SnapshotContributor#readSnapshot}. The reader of a capture of a {@link StateSnapshotBuffer} checks that the part is the next
     * captured part at the same place and reads it from its own values, which it must read exactly. A part read from inside another part is
     * read in place.
     *
     * @param part the contributor
     * @throws IOException if the snapshot ends early or does not fit the part, or a captured part is another part, elsewhere or not read exactly
     */
    public void readPart(@NotNull SnapshotContributor part) throws IOException {
        Capture capture = this.capture;

        if (capture == null || this.partDepth > 0) {
            part.readSnapshot(this);

            return;
        }

        SnapshotPartTable table = capture.getBuffer().getPartTable();
        int index = this.nextPart;

        if (index >= table.getCount()) {
            throw Exceptions.newIOException("The game reads the part {0} after the {1} parts of the state snapshot.",
                                            part.getClass().getName(), index);
        }

        SnapshotContributor written = table.getPart(index);

        if (!capture.getPartMatch().matches(written, part)) {
            throw Exceptions.newIOException("The state snapshot holds the part {0} at {1}, where the game reads the part {2}.",
                                            written.getClass().getName(), index, part.getClass().getName());
        }

        if (this.position != table.getOffset(index)) {
            throw Exceptions.newIOException("The game reads the part {0} at {1}, where the state snapshot holds it at {2}.",
                                            part.getClass().getName(), this.position, table.getOffset(index));
        }

        StateSnapshotWriter partWriter = capture.getBuffer().getPartWriter(index);
        byte[] frameValues = this.values;
        int framePosition = this.position;
        int frameLimit = this.limit;
        SnapshotConstants frameConstants = this.constants;

        this.values    = partWriter.getBuffer();
        this.position  = 0;
        this.limit     = partWriter.getLength();
        this.constants = partWriter.findConstants();
        this.nextPart  = index + 1;
        this.partDepth = 1;

        try {
            part.readSnapshot(this);

            if (this.position != this.limit) {
                throw Exceptions.newIOException("The part {0} of the state snapshot holds {1} values it does not read.",
                                                part.getClass().getName(), this.limit - this.position);
            }
        } finally {
            this.values    = frameValues;
            this.position  = framePosition;
            this.limit     = frameLimit;
            this.constants = frameConstants;
            this.partDepth = 0;
        }
    }

    /**
     * Reads an {@code int} value.
     *
     * @return the value
     * @throws IOException if the snapshot ends
     */
    public int readInt() throws IOException {
        int offset = this.take(Integer.BYTES);

        return (int) INTS.get(this.values, offset);
    }

    /**
     * Reads a {@code long} value.
     *
     * @return the value
     * @throws IOException if the snapshot ends
     */
    public long readLong() throws IOException {
        int offset = this.take(Long.BYTES);

        return (long) LONGS.get(this.values, offset);
    }

    /**
     * Reads a {@code float} value from its raw IEEE 754 bits ({@link StateSnapshotWriter#writeFloat}).
     *
     * @return the value
     * @throws IOException if the snapshot ends
     */
    public float readFloat() throws IOException {
        return Float.intBitsToFloat(this.readInt());
    }

    /**
     * Reads a {@code boolean} value.
     *
     * @return the value
     * @throws IOException if the snapshot ends or the byte is neither {@code 0} nor {@code 1}
     */
    public boolean readBoolean() throws IOException {
        int value = this.values[this.take(Byte.BYTES)] & 0xFF;

        if (value > 1) {
            throw Exceptions.newIOException("Invalid boolean value {0} in the state snapshot.", value);
        }

        return value == 1;
    }

    /**
     * Reads the number of items of an array or a list whose size the snapshot decides and checks it against the bytes left, each item taking at
     * least the given number of bytes.
     *
     * @param minimumItemSize the fewest bytes one item takes in the snapshot, at least {@code 1}
     * @return the count, {@code 0} or more
     * @throws IOException              if the snapshot ends or the count is negative or needs more bytes than are left
     * @throws IllegalArgumentException if the item size is below {@code 1}
     */
    public int readCount(int minimumItemSize) throws IOException {
        if (minimumItemSize < 1) {
            throw Exceptions.newIllegalArgumentException("The item size of a count must be at least 1: {0}", minimumItemSize);
        }

        int count = this.readInt();
        int largestCount = (this.limit - this.position) / minimumItemSize;

        if (count < 0 || count > largestCount) {
            throw Exceptions.newIOException("The state snapshot holds the count {0}, out of 0..{1} for the bytes left.", count, largestCount);
        }

        return count;
    }

    /**
     * Reads the length of an array and checks it.
     *
     * @param expectedLength the length of the array the values are read into
     * @return the length
     * @throws IOException if the snapshot ends or the length differs
     */
    public int readLength(int expectedLength) throws IOException {
        int length = this.readInt();

        if (length != expectedLength) {
            throw Exceptions.newIOException("The state snapshot holds {0} values where the game holds {1}.", length, expectedLength);
        }

        return length;
    }

    /**
     * Reads an {@code int} array written by {@link StateSnapshotWriter#writeInts} into an array of the same length.
     *
     * @param values receives the values
     * @throws IOException if the snapshot ends or the written array has another length
     */
    public void readInts(int @NotNull [] values) throws IOException {
        this.readLength(values.length);

        int offset = this.take(Math.multiplyExact(values.length, Integer.BYTES));
        byte[] source = this.values;

        for (int index = 0; index < values.length; index++) {
            values[index] = (int) INTS.get(source, offset + index * Integer.BYTES);
        }
    }

    /**
     * Reads an {@code int} array written by {@link StateSnapshotWriter#writeInts} whose length the snapshot decides.
     *
     * @return the created array
     * @throws IOException if the snapshot ends before the values or the length is negative or needs more bytes than are left
     */
    public int @NotNull [] readIntArray() throws IOException {
        int length = this.readCount(Integer.BYTES);
        int[] values = new int[length];
        int offset = this.take(length * Integer.BYTES);
        byte[] source = this.values;

        for (int index = 0; index < length; index++) {
            values[index] = (int) INTS.get(source, offset + index * Integer.BYTES);
        }

        return values;
    }

    /**
     * Reads a {@code long} array written by {@link StateSnapshotWriter#writeLongs} into an array of the same length.
     *
     * @param values receives the values
     * @throws IOException if the snapshot ends or the written array has another length
     */
    public void readLongs(long @NotNull [] values) throws IOException {
        this.readLength(values.length);

        int offset = this.take(Math.multiplyExact(values.length, Long.BYTES));
        byte[] source = this.values;

        for (int index = 0; index < values.length; index++) {
            values[index] = (long) LONGS.get(source, offset + index * Long.BYTES);
        }
    }

    /**
     * Reads a {@code float} array written by {@link StateSnapshotWriter#writeFloats} into an array of the same length.
     *
     * @param values receives the values
     * @throws IOException if the snapshot ends or the written array has another length
     */
    public void readFloats(float @NotNull [] values) throws IOException {
        this.readLength(values.length);

        int offset = this.take(Math.multiplyExact(values.length, Float.BYTES));
        byte[] source = this.values;

        for (int index = 0; index < values.length; index++) {
            values[index] = Float.intBitsToFloat((int) INTS.get(source, offset + index * Float.BYTES));
        }
    }

    /**
     * Reads a {@code boolean} array written by {@link StateSnapshotWriter#writeBooleans} into an array of the same length.
     *
     * @param values receives the values
     * @throws IOException if the snapshot ends, the written array has another length or a value is no {@code boolean}
     */
    public void readBooleans(boolean @NotNull [] values) throws IOException {
        this.readLength(values.length);

        for (int index = 0; index < values.length; index++) {
            values[index] = this.readBoolean();
        }
    }

    /**
     * Reads a {@code short} array written by {@link StateSnapshotWriter#writeShorts} into an array of the same length.
     *
     * @param values receives the values
     * @throws IOException if the snapshot ends or the written array has another length
     */
    public void readShorts(short @NotNull [] values) throws IOException {
        this.readLength(values.length);

        int offset = this.take(Math.multiplyExact(values.length, Short.BYTES));
        byte[] source = this.values;

        for (int index = 0; index < values.length; index++) {
            values[index] = (short) SHORTS.get(source, offset + index * Short.BYTES);
        }
    }

    /**
     * Reads a {@code byte} array written by {@link StateSnapshotWriter#writeBytes} into an array of the same length.
     *
     * @param values receives the values
     * @throws IOException if the snapshot ends or the written array has another length
     */
    public void readBytes(byte @NotNull [] values) throws IOException {
        this.readLength(values.length);

        int offset = this.take(values.length);

        System.arraycopy(this.values, offset, values, 0, values.length);
    }

    /**
     * Reads a {@code byte} array written by {@link StateSnapshotWriter#writeBytes} whose length the snapshot decides.
     *
     * @return the created array
     * @throws IOException if the snapshot ends before the values or the length is negative or needs more bytes than are left
     */
    public byte @NotNull [] readByteArray() throws IOException {
        byte[] values = new byte[this.readCount(Byte.BYTES)];
        int offset = this.take(values.length);

        System.arraycopy(this.values, offset, values, 0, values.length);

        return values;
    }

    /**
     * Reads a byte range written by {@link StateSnapshotWriter#writeByteRange} into a range of an array; the snapshot holds no length of it.
     *
     * @param values receives the values
     * @param offset the index of the first value read into
     * @param length the number of values
     * @throws IOException               if the snapshot ends before the values
     * @throws IndexOutOfBoundsException if the range is not inside the array
     */
    public void readByteRange(byte @NotNull [] values, int offset, int length) throws IOException {
        Objects.checkFromIndexSize(offset, length, values.length);

        int source = this.take(length);

        System.arraycopy(this.values, source, values, offset, length);
    }

    /**
     * Reads a {@code byte} array written by {@link StateSnapshotWriter#writeConstantBytes}: the array the capture keeps by reference, or an array
     * created from the written bytes.
     *
     * @return the array, which the caller does not change
     * @throws IOException if the snapshot ends before the values, the length is negative or needs more bytes than are left, or the capture keeps no such array
     */
    public byte @NotNull [] readConstantBytes() throws IOException {
        SnapshotConstants table = this.constants;

        if (table == null) {
            return this.readByteArray();
        }

        int entry = this.position;
        int length = this.readInt();
        int index = this.readInt();

        if (index < 0 || index >= table.getCount() || table.getOffset(index) != entry || table.get(index).length != length) {
            throw Exceptions.newIOException("The state snapshot names no constant array of {0} bytes at index {1}.", length, index);
        }

        return table.get(index);
    }

    /**
     * Reads whether an optional part of the state exists ({@link StateSnapshotWriter#writePresence}) and checks it against the part of the game.
     *
     * @param part the part of the game, or {@code null} if the game does not have it
     * @param name the name of the part in the failure message
     * @return {@code true} if the part exists and the caller reads its values next, {@code false} otherwise
     * @throws IOException if the snapshot ends or the game and the snapshot differ in whether the part exists
     */
    @Contract("null, _ -> false; !null, _ -> true")
    public boolean readPresence(@Nullable Object part, @NotNull String name) throws IOException {
        boolean present = part != null;
        boolean written = this.readBoolean();

        if (written && !present) {
            throw Exceptions.newIOException("The state snapshot holds the {0}, which the game does not have.", name);
        }

        if (present && !written) {
            throw Exceptions.newIOException("The game has the {0}, which the state snapshot does not hold.", name);
        }

        return present;
    }

    /**
     * Reads a reference to a content type of the game's content.
     *
     * @param <T>  the identity type
     * @param kind the kind, such as {@code UnitType.KIND}
     * @return the type, or {@code null} if the reference names none
     * @throws IOException              if the snapshot ends or the index names no type of the registry
     * @throws IllegalArgumentException if the content has no registry of the kind
     */
    public <T extends ContentType> @Nullable T readType(@NotNull ContentKind<T> kind) throws IOException {
        return this.readType(this.types.getTypes(kind));
    }

    /**
     * Reads a reference to a content type of a registry.
     *
     * @param <T>   the identity type
     * @param types the registry the reference names a type of
     * @return the type, or {@code null} if the reference names none
     * @throws IOException if the snapshot ends or the index names no type of the registry
     */
    public <T extends ContentType> @Nullable T readType(@NotNull TypeRegistry<T> types) throws IOException {
        int index = this.readInt();

        if (index == TypeRegistry.NO_INDEX) {
            return null;
        }

        if (index < 0 || index >= types.getCount()) {
            throw Exceptions.newIOException("The state snapshot names the {0} {1} of {2}.", types.getKindName(), index, types.getCount());
        }

        return types.get(index);
    }

    /**
     * Reads a reference to a player of the game.
     *
     * @return the player, or {@code null} if the reference names none
     * @throws IOException if the snapshot ends or the index names no player of the game
     */
    public @Nullable Player readPlayer() throws IOException {
        int index = this.readInt();

        if (index == StateSnapshotWriter.NO_PLAYER) {
            return null;
        }

        if (index < 0 || index >= this.players.size()) {
            throw Exceptions.newIOException("The state snapshot names the player {0} of {1}.", index, this.players.size());
        }

        return this.players.get(index);
    }

    /**
     * Sets the values of the next reads; the reader keeps its game.
     *
     * @param values the array that holds the values
     * @param offset the index of the first byte of the values
     * @param length the number of bytes of the values
     */
    void reset(byte @NotNull [] values, int offset, int length) {
        this.values   = values;
        this.position = offset;
        this.limit    = Math.addExact(offset, length);
    }

    /**
     * Takes a number of bytes from the position on.
     *
     * @return the offset of the taken bytes
     * @throws IOException if fewer bytes are left
     */
    private int take(int count) throws IOException {
        int offset = this.position;

        if (count > this.limit - offset) {
            throw Exceptions.newIOException("The state snapshot ends early.");
        }

        this.position = offset + count;

        return offset;
    }
}
