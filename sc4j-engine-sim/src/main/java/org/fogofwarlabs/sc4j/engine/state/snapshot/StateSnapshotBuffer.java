package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Arrays;

/**
 * Holds the state of one game between two ticks like a {@link StateSnapshot}, in an array that every capture reuses: a capture overwrites the
 * previous one and grows the array only when the state needs more room. A rollback timeline keeps a ring of buffers and captures one at each of
 * its snapshot ticks without allocating a new array each time.
 * <p>
 * A capture keeps the game's state hash when asked; a capture without it computes no state hash. A restore checks the restored state against
 * the captured state hash when asked, as the restore of a {@link StateSnapshot} always does, which needs a capture with the hash; an unchecked
 * restore computes no state hash.
 * <p>
 * A buffer is mutable and not thread-safe; {@link #toSnapshot()} copies its capture into an immutable {@link StateSnapshot}.
 */
public final class StateSnapshotBuffer {
    private final @NotNull StateSnapshotWriter writer;

    private boolean captured;
    private int tick;
    private long stateHash;
    private boolean hashed;

    /**
     * Creates a {@link StateSnapshotBuffer} instance without capture.
     */
    public StateSnapshotBuffer() {
        this.writer = new StateSnapshotWriter();

        this.captured  = false;
        this.tick      = 0;
        this.stateHash = 0L;
        this.hashed    = false;
    }

    /**
     * @return {@code true} if the buffer holds a capture, {@code false} otherwise
     */
    public boolean isCaptured() {
        return this.captured;
    }

    /**
     * @return the tick of the captured game, the next tick it runs, {@code 0} without capture
     */
    public int getTick() {
        return this.tick;
    }

    /**
     * @return the state hash of the captured game, {@code 0} without a capture that keeps it ({@link #isHashed()})
     */
    public long getStateHash() {
        return this.stateHash;
    }

    /**
     * @return {@code true} if the buffer holds a capture with the game's state hash, {@code false} otherwise
     */
    public boolean isHashed() {
        return this.hashed;
    }

    /**
     * @return the number of bytes of the captured values, {@code 0} without capture
     */
    public int getSize() {
        return this.writer.getLength();
    }


    /**
     * Captures the state of a game between two ticks into the buffer with its state hash ({@code capture(game, true)}), replacing the previous
     * capture. The one-argument {@link #restore(SnapshotSubject)} does not check that hash; a checked restore passes {@code true}.
     *
     * @param game the game
     * @throws IllegalStateException if a system of the game contributes to the state hash but writes no snapshot, a system cannot write its state in this game ({@link SnapshotContributor#canSnapshot()}), or the scratch slot of a pool is held ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#acquireScratch()})
     */
    public void capture(@NotNull SnapshotSubject game) {
        this.capture(game, true);
    }

    /**
     * Captures the state of a game between two ticks into the buffer, replacing the previous capture. The capture keeps the game's state hash if
     * asked.
     *
     * @param game   the game
     * @param hashed {@code true} to keep the state hash, {@code false} to compute none
     * @throws IllegalStateException if a system of the game contributes to the state hash but writes no snapshot, a system cannot write its state in this game ({@link SnapshotContributor#canSnapshot()}), or the scratch slot of a pool is held ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#acquireScratch()})
     */
    public void capture(@NotNull SnapshotSubject game, boolean hashed) {
        this.captured = false;
        this.hashed   = false;
        this.writer.reset(game.getTypes());

        game.writeSnapshot(this.writer);

        this.tick      = game.getTick();
        this.stateHash = hashed ? game.computeStateHash() : 0L;
        this.hashed    = hashed;
        this.captured  = true;
    }

    /**
     * Restores the capture into a game created from the definition and the setup of the captured game, replacing its state, without checking
     * the restored state hash ({@code restore(game, false)}), although the one-argument {@link #capture(SnapshotSubject)} keeps that hash; the
     * buffer keeps its capture. Once the values are read, the game brings its local state in line with the read shared state
     * ({@link SnapshotSubject#rebuildLocalState()}).
     *
     * @param game the game
     * @throws IOException           if the values do not fit the game
     * @throws IllegalStateException if the buffer holds no capture, a system of the game contributes to the state hash but reads no snapshot, or a system cannot read its state in this game ({@link SnapshotContributor#canSnapshot()})
     */
    public void restore(@NotNull SnapshotSubject game) throws IOException {
        this.restore(game, false);
    }

    /**
     * Restores the capture into a game created from the definition and the setup of the captured game, replacing its state; the buffer keeps its
     * capture. Once the values are read, the game brings its local state in line with the read shared state.
     * <p>
     * A checked restore does what {@link StateSnapshot#restore} does: it checks that the read state reaches the captured state hash, which needs a
     * capture with the hash ({@link #isHashed()}), and that bringing the local state in line keeps it
     * ({@link SnapshotSubject#rebuildLocalState(long)}). An unchecked restore computes no state hash
     * ({@link SnapshotSubject#rebuildLocalState()}).
     *
     * @param game    the game
     * @param checked {@code true} to check the restored state against the captured state hash, {@code false} to compute none
     * @throws IOException           if the values do not fit the game, or a checked restore does not reach the captured state hash
     * @throws IllegalStateException if the buffer holds no capture, a checked restore's capture has no state hash, a system of the game contributes to the state hash but reads no snapshot, a system cannot read its state in this game ({@link SnapshotContributor#canSnapshot()}), or bringing the local state in line changed the state hash of a checked restore
     */
    public void restore(@NotNull SnapshotSubject game, boolean checked) throws IOException {
        if (!this.captured) {
            throw Exceptions.newIllegalStateException("The state snapshot buffer holds no capture.");
        }

        if (checked && !this.hashed) {
            throw Exceptions.newIllegalStateException("The state snapshot buffer holds no capture with the state hash.");
        }

        StateSnapshot.readValues(game, this.writer.getBuffer(), this.writer.getLength());

        if (checked) {
            StateSnapshot.checkStateHash(game, this.stateHash);
            game.rebuildLocalState(this.stateHash);
        } else {
            game.rebuildLocalState();
        }
    }

    /**
     * Creates an immutable snapshot of the capture.
     *
     * @return the created {@link StateSnapshot} instance
     * @throws IllegalStateException if the buffer holds no capture with the game's state hash
     */
    public @NotNull StateSnapshot toSnapshot() {
        if (!this.captured || !this.hashed) {
            throw Exceptions.newIllegalStateException("The state snapshot buffer holds no capture with the state hash.");
        }

        return new StateSnapshot(this.tick, this.stateHash, Arrays.copyOf(this.writer.getBuffer(), this.writer.getLength()));
    }
}
