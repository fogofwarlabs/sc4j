package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.ContentType;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Writes the values of a state snapshot in memory, for the {@link SnapshotContributor}s of one game ({@link StateSnapshot#capture}).
 * <p>
 * Encoding (big-endian, {@link DataOutputStream}): an {@code int} in four bytes, a {@code long} in eight, a {@code short} in two, a {@code boolean}
 * in one byte ({@code 1} or {@code 0}); an array as its length (four bytes) and its values; whether an optional part exists as a {@code boolean}
 * in front of the part ({@link #writePresence}). References are written as plain values: an entity reference in its {@code long} form
 * ({@link org.fogofwarlabs.sc4j.engine.entity.EntityRef#encode()}), an entity as its slot index ({@code 0} for none), a content type as its index
 * in the content of the game ({@link TypeRegistry#NO_INDEX} for none), a player as its slot index ({@link #NO_PLAYER} for none).
 */
public final class StateSnapshotWriter {
    /**
     * The value written for a missing player.
     */
    public static final int NO_PLAYER = -1;

    /**
     * Collects the written values in a growable array that a reused writer keeps.
     */
    private static final class ValueBytes extends ByteArrayOutputStream {
        private byte @NotNull [] getArray() {
            return this.buf;
        }
    }

    private final @NotNull ValueBytes bytes;
    private final @NotNull DataOutputStream output;

    private @Nullable TypeResolver types;

    /**
     * Creates a {@link StateSnapshotWriter} instance with no values; {@link #reset} names the content of the game it writes. Only the engine's
     * snapshot and record classes create writers.
     */
    @ApiStatus.Internal
    public StateSnapshotWriter() {
        this.bytes  = new ValueBytes();
        this.output = new DataOutputStream(this.bytes);

        this.types = null;
    }

    /**
     * Writes an {@code int} value.
     *
     * @param value the value
     */
    public void writeInt(int value) {
        try {
            this.output.writeInt(value);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Writes a {@code long} value.
     *
     * @param value the value
     */
    public void writeLong(long value) {
        try {
            this.output.writeLong(value);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Writes a {@code boolean} value.
     *
     * @param value the value
     */
    public void writeBoolean(boolean value) {
        try {
            this.output.writeBoolean(value);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Writes the length and every value of an {@code int} array, in index order.
     *
     * @param values the values
     */
    public void writeInts(int @NotNull [] values) {
        this.writeInt(values.length);

        for (int value : values) {
            this.writeInt(value);
        }
    }

    /**
     * Writes the length and every value of a {@code long} array, in index order.
     *
     * @param values the values
     */
    public void writeLongs(long @NotNull [] values) {
        this.writeInt(values.length);

        for (long value : values) {
            this.writeLong(value);
        }
    }

    /**
     * Writes the length and every value of a {@code boolean} array, in index order.
     *
     * @param values the values
     */
    public void writeBooleans(boolean @NotNull [] values) {
        this.writeInt(values.length);

        for (boolean value : values) {
            this.writeBoolean(value);
        }
    }

    /**
     * Writes the length and every value of a {@code short} array, in index order.
     *
     * @param values the values
     */
    public void writeShorts(short @NotNull [] values) {
        this.writeInt(values.length);

        try {
            for (short value : values) {
                this.output.writeShort(value);
            }
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Writes the length and every value of a {@code byte} array, in index order.
     *
     * @param values the values
     */
    public void writeBytes(byte @NotNull [] values) {
        this.writeInt(values.length);

        try {
            this.output.write(values);
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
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
     * @return the values written so far, copied
     */
    byte @NotNull [] toByteArray() {
        return this.bytes.toByteArray();
    }

    /**
     * @return the array that holds the values written so far from index {@code 0}, without copying; it may be longer than the values
     */
    @ApiStatus.Internal
    public byte @NotNull [] getBuffer() {
        return this.bytes.getArray();
    }

    /**
     * @return the number of bytes written so far
     */
    @ApiStatus.Internal
    public int getLength() {
        return this.bytes.size();
    }

    /**
     * Discards the values written so far and keeps the array for the next ones, which name the types of a content.
     *
     * @param types the content of the game the next values are written from
     */
    @ApiStatus.Internal
    public void reset(@NotNull TypeResolver types) {
        this.bytes.reset();

        this.types = types;
    }
}
