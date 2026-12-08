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

/**
 * Reads the values of a state snapshot back into one game ({@link StateSnapshot#restore}), for its {@link SnapshotContributor}s, in the
 * encoding of {@link StateSnapshotWriter}. References are read back as the objects of the reading game: an entity of a pool, a content type
 * of the game's content ({@link #getTypes()}), a player of the game. The reader knows the game only through these three; it hands no game
 * object to the contributors.
 * <p>
 * Every read checks what it reads: an array must have the length of the part it is read into, an array or a list whose size the snapshot decides
 * must fit in the bytes not read yet ({@link #readCount}), a reference must name an object of the game, and the game and the snapshot must agree
 * on whether an optional part exists. A snapshot that ends early is reported as an {@link IOException} too.
 * <p>
 * The reader reads the values in place from their array; a record of the engine reuses one reader for every read ({@link #reset}).
 */
public final class StateSnapshotReader {
    private static final @NotNull VarHandle SHORTS = MethodHandles.byteArrayViewVarHandle(short[].class, ByteOrder.BIG_ENDIAN);
    private static final @NotNull VarHandle INTS = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.BIG_ENDIAN);
    private static final @NotNull VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.BIG_ENDIAN);

    private final @NotNull TypeResolver types;
    private final @NotNull List<@NotNull Player> players;

    private byte @NotNull [] values;
    private int position;
    private int limit;

    /**
     * Creates a {@link StateSnapshotReader} instance over the values of a snapshot. Only the engine's snapshot and record classes create
     * readers.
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
        this.types   = types;
        this.players = players;

        this.values   = values;
        this.position = offset;
        this.limit    = Math.addExact(offset, length);
    }

    /**
     * @return the content of the game the snapshot is read into, whose registries the type references name
     */
    public @NotNull TypeResolver getTypes() {
        return this.types;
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
     * Reads the number of items of an array or a list whose size the snapshot decides, such as the entries of a value, and checks it against the
     * bytes not read yet before the caller creates anything of that size: every item takes at least the given number of bytes.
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
     * Reads whether an optional part of the state exists, as {@link StateSnapshotWriter#writePresence} wrote it in front of the part's values,
     * and checks it against the part of the game the snapshot is read into.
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
     * @return {@code true} if every value of the snapshot was read, {@code false} otherwise
     */
    boolean isFinished() {
        return this.position == this.limit;
    }


    /**
     * Sets the values the next reads read, from their start; the reader keeps the game it reads into.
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
