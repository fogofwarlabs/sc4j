package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.jetbrains.annotations.NotNull;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Holds the complete simulation state of one game between two ticks: the values every {@link SnapshotContributor} of the game wrote, in the
 * order of {@link SnapshotSubject#writeSnapshot}, then the local section, the values of this machine's own local state in the order of
 * {@link SnapshotSubject#writeLocalSnapshot}, with the tick and the state hash of the tick when it was captured. {@link #restore} reads both
 * into another game created from the same definition and setup, which then runs every later tick as the captured game would have; a save game
 * and a replay seek are built on it. The state hash covers the shared values only.
 * <p>
 * A snapshot that goes to another machine, such as the start snapshot of a replay, leaves the local section out ({@link #withoutLocalSection()});
 * {@link #restoreShared} reads it and keeps the local state of the game it restores into.
 * <p>
 * Wire form ({@link #write}, big-endian): the tick (four bytes), the state hash (eight bytes), the length of the shared values (four bytes), the
 * shared values ({@link StateSnapshotWriter}), the length of the local section (four bytes) and its values. A snapshot is immutable.
 */
public final class StateSnapshot {
    /**
     * Captures the state of a game between two ticks: the shared state and the local section.
     *
     * @param game the game
     * @return the created {@link StateSnapshot} instance
     * @throws IllegalStateException if a system of the game contributes to the state hash but writes no snapshot, a system cannot write its state in this game ({@link SnapshotContributor#canSnapshot()}), or the scratch slot of a pool is held ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#acquireScratch()})
     */
    public static @NotNull StateSnapshot capture(@NotNull SnapshotSubject game) {
        StateSnapshotWriter writer = new StateSnapshotWriter();

        writer.reset(game.getTypes());
        game.writeSnapshot(writer);

        int sharedLength = writer.getLength();

        game.writeLocalSnapshot(writer);

        byte[] buffer = writer.getBuffer();
        byte[] values = Arrays.copyOf(buffer, sharedLength);
        byte[] localValues = Arrays.copyOfRange(buffer, sharedLength, writer.getLength());

        return new StateSnapshot(game.getTick(), game.computeStateHash(), values, localValues);
    }

    /**
     * Reads the wire form of a snapshot ({@link #write}).
     *
     * @param input the input
     * @return the created {@link StateSnapshot} instance
     * @throws IOException if the input ends early or a length is invalid
     */
    public static @NotNull StateSnapshot read(@NotNull DataInputStream input) throws IOException {
        int tick = input.readInt();
        long stateHash = input.readLong();
        byte[] values = readPart(input, "state snapshot");
        byte[] localValues = readPart(input, "local section");

        return new StateSnapshot(tick, stateHash, values, localValues);
    }

    /**
     * Reads the length and the values of one part of the wire form.
     */
    private static byte @NotNull [] readPart(@NotNull DataInputStream input, @NotNull String name) throws IOException {
        int length = input.readInt();

        if (length < 0) {
            throw Exceptions.newIOException("Invalid {0} length: {1}", name, length);
        }

        byte[] values = input.readNBytes(length);

        if (values.length != length) {
            throw Exceptions.newIOException("The {0} of {1} bytes ends after {2} bytes.", name, length, values.length);
        }

        return values;
    }

    /**
     * Reads the shared values of a snapshot into a game, without checking the restored state hash.
     *
     * @param game   the game
     * @param values the array that holds the values
     * @param offset the index of the first byte of the values
     * @param length the number of bytes of the values
     * @throws IOException if the values do not fit the game
     */
    static void readValues(@NotNull SnapshotSubject game, byte @NotNull [] values, int offset, int length) throws IOException {
        StateSnapshotReader reader = createReader(game, values, offset, length);

        game.readSnapshot(reader);

        if (!reader.isFinished()) {
            throw Exceptions.newIOException("The state snapshot holds values the game does not read.");
        }
    }

    /**
     * Reads the local section of a snapshot into a game.
     *
     * @param game   the game
     * @param values the array that holds the values of the local section
     * @param offset the index of the first byte of the local section
     * @param length the number of bytes of the local section
     * @throws IOException if the local section does not fit the game
     */
    static void readLocalValues(@NotNull SnapshotSubject game, byte @NotNull [] values, int offset, int length) throws IOException {
        StateSnapshotReader reader = createReader(game, values, offset, length);

        game.readLocalSnapshot(reader);

        if (!reader.isFinished()) {
            throw Exceptions.newIOException("The local section of the state snapshot holds values the game does not read.");
        }
    }

    private static @NotNull StateSnapshotReader createReader(@NotNull SnapshotSubject game, byte @NotNull [] values, int offset, int length) {
        List<Player> players = new ArrayList<>(game.getPlayerCount());

        for (int index = 0; index < game.getPlayerCount(); index++) {
            players.add(game.getPlayer(index));
        }

        return new StateSnapshotReader(game.getTypes(), players, values, offset, length);
    }

    /**
     * Checks that a game whose values a restore just read reaches the captured state hash.
     *
     * @param game         the game
     * @param capturedHash the state hash of the captured game
     * @throws IOException if the game's state hash is another one
     */
    static void checkStateHash(@NotNull SnapshotSubject game, long capturedHash) throws IOException {
        long restoredHash = game.computeStateHash();

        if (restoredHash != capturedHash) {
            throw Exceptions.newIOException("The restored game has the state hash {0}, the snapshot {1}.",
                                            Long.toHexString(restoredHash), Long.toHexString(capturedHash));
        }
    }


    private final int tick;
    private final long stateHash;
    private final byte @NotNull [] values;
    private final byte @NotNull [] localValues;

    StateSnapshot(int tick, long stateHash, byte @NotNull [] values, byte @NotNull [] localValues) {
        this.tick        = tick;
        this.stateHash   = stateHash;
        this.values      = values;
        this.localValues = localValues;
    }

    /**
     * @return the tick of the captured game: the next tick it runs, paused ticks counted
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the state hash of the captured game, which a restored game reaches
     */
    public long getStateHash() {
        return this.stateHash;
    }

    /**
     * @return the number of bytes of the values: the shared values and the local section
     */
    public int getSize() {
        return this.values.length + this.localValues.length;
    }

    /**
     * @return the number of bytes of the local section, {@code 0} for a snapshot without it
     */
    public int getLocalSize() {
        return this.localValues.length;
    }


    /**
     * Creates a copy of the snapshot without the local section: the same tick, state hash and shared values, an empty local section. A restore
     * of the copy restores the shared part only ({@link #restoreShared}).
     *
     * @return the created {@link StateSnapshot} instance, or this snapshot if its local section is empty
     */
    public @NotNull StateSnapshot withoutLocalSection() {
        if (this.localValues.length == 0) {
            return this;
        }

        return new StateSnapshot(this.tick, this.stateHash, this.values, new byte[0]);
    }

    /**
     * Restores the snapshot into a game created from the definition and the setup of the captured game, replacing its state, and checks it:
     * afterwards the game's state hash is the captured one. Once the shared values are read and checked, the game reads the local section, then
     * brings the local state outside it in line with the read state and checks that the state hash stays the captured one
     * ({@link SnapshotSubject#rebuildLocalState(long)}).
     * <p>
     * The values do not fit the game when a part has another size, a reference is unknown, an optional part exists in only one of them or values
     * are left over. A failed restore leaves the game in a partly restored state; the caller discards it.
     *
     * @param game the game
     * @throws IOException           if the values do not fit the game, the local section is left out ({@link #withoutLocalSection()}) or the restored game does not reach the captured state hash
     * @throws IllegalStateException if a system of the game contributes to the state hash but reads no snapshot, a system cannot read its state in this game ({@link SnapshotContributor#canSnapshot()}), or bringing the local state in line changed the state hash
     */
    public void restore(@NotNull SnapshotSubject game) throws IOException {
        readValues(game, this.values, 0, this.values.length);
        checkStateHash(game, this.stateHash);
        readLocalValues(game, this.localValues, 0, this.localValues.length);

        game.rebuildLocalState(this.stateHash);
    }

    /**
     * Restores the shared values of the snapshot into a game created from the definition and the setup of the captured game, replacing its shared
     * state, and checks it as {@link #restore} does; the local section stays unread and the game keeps its own local state. Once the shared values
     * are read and checked, the game brings the local state outside the local section in line with the read state
     * ({@link SnapshotSubject#rebuildLocalState(long)}). A snapshot without local section ({@link #withoutLocalSection()}) restores this way.
     *
     * @param game the game
     * @throws IOException           if the values do not fit the game or the restored game does not reach the captured state hash
     * @throws IllegalStateException if a system of the game contributes to the state hash but reads no snapshot, a system cannot read its state in this game ({@link SnapshotContributor#canSnapshot()}), or bringing the local state in line changed the state hash
     */
    public void restoreShared(@NotNull SnapshotSubject game) throws IOException {
        readValues(game, this.values, 0, this.values.length);
        checkStateHash(game, this.stateHash);

        game.rebuildLocalState(this.stateHash);
    }

    /**
     * Writes the wire form of the snapshot.
     *
     * @param output the output
     * @throws IOException if the output fails
     */
    public void write(@NotNull DataOutputStream output) throws IOException {
        output.writeInt(this.tick);
        output.writeLong(this.stateHash);
        output.writeInt(this.values.length);
        output.write(this.values);
        output.writeInt(this.localValues.length);
        output.write(this.localValues);
    }
}
