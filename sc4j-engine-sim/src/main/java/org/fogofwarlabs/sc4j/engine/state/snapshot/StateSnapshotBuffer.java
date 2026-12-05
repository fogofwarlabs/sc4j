package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Arrays;

/**
 * Holds the state of one game between two ticks like a {@link StateSnapshot}, in an array that every capture reuses: a capture overwrites the
 * previous one and grows the array only when the state needs more room. A rollback timeline keeps a ring of buffers and captures one per tick
 * without allocating a new array each time.
 * <p>
 * A buffer is mutable and not thread-safe; {@link #toSnapshot()} copies its capture into an immutable {@link StateSnapshot}.
 */
public final class StateSnapshotBuffer {
    private final @NotNull StateSnapshotWriter writer;

    private boolean captured;
    private int tick;
    private long stateHash;

    /**
     * Creates a {@link StateSnapshotBuffer} instance without capture.
     */
    public StateSnapshotBuffer() {
        this.writer = new StateSnapshotWriter();

        this.captured  = false;
        this.tick      = 0;
        this.stateHash = 0L;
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
     * @return the state hash of the captured game, {@code 0} without capture
     */
    public long getStateHash() {
        return this.stateHash;
    }

    /**
     * @return the number of bytes of the captured values, {@code 0} without capture
     */
    public int getSize() {
        return this.writer.getLength();
    }


    /**
     * Captures the state of a game between two ticks into the buffer, replacing the previous capture.
     *
     * @param game the game
     * @throws IllegalStateException if a system of the game contributes to the state hash but writes no snapshot, or the scratch slot of a pool is held ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#acquireScratch()})
     */
    public void capture(@NotNull SnapshotSubject game) {
        this.captured = false;
        this.writer.reset(game.getTypes());

        game.writeSnapshot(this.writer);

        this.tick      = game.getTick();
        this.stateHash = game.computeStateHash();
        this.captured  = true;
    }

    /**
     * Restores the capture into a game created from the definition and the setup of the captured game, replacing its state, as
     * {@link StateSnapshot#restore} does; the buffer keeps its capture. Unlike a snapshot read from elsewhere, the restore does not check the
     * state hash of the read state: the capture comes from a game of this process, and a game that hashes state it does not snapshot cannot
     * capture one. Once the values are read, the game brings its local state in line with the read shared state
     * ({@link SnapshotSubject#rebuildLocalState}).
     *
     * @param game the game
     * @throws IOException           if the values do not fit the game
     * @throws IllegalStateException if the buffer holds no capture, a system of the game contributes to the state hash but reads no snapshot, or bringing the local state in line changed the state hash
     */
    public void restore(@NotNull SnapshotSubject game) throws IOException {
        if (!this.captured) {
            throw Exceptions.newIllegalStateException("The state snapshot buffer holds no capture.");
        }

        StateSnapshot.readValues(game, this.writer.getBuffer(), this.writer.getLength());

        game.rebuildLocalState(this.stateHash);
    }

    /**
     * Creates an immutable snapshot of the capture.
     *
     * @return the created {@link StateSnapshot} instance
     * @throws IllegalStateException if the buffer holds no capture
     */
    public @NotNull StateSnapshot toSnapshot() {
        if (!this.captured) {
            throw Exceptions.newIllegalStateException("The state snapshot buffer holds no capture.");
        }

        return new StateSnapshot(this.tick, this.stateHash, Arrays.copyOf(this.writer.getBuffer(), this.writer.getLength()));
    }
}
