package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;

/**
 * Holds the state of one game between two ticks like a {@link StateSnapshot}, in an array that every capture reuses and grows when needed.
 * <p>
 * A capture keeps the game's state hash on request, and a checked restore compares against it. The shared state and the local section are
 * kept apart: {@link #restore(SnapshotSubject, boolean)} reads both, {@link #restoreShared} reads the shared state only. Either way the game then
 * rebuilds its remaining local state ({@link LocalStateRebuilder}).
 * <p>
 * A capture may name a reference capture of the same game: a part whose revision did not change since then is copied from it
 * ({@link SnapshotContributor#getSnapshotRevision()}).
 * <p>
 * A buffer is mutable and not thread-safe; {@link #toSnapshot()} copies its capture into an immutable {@link StateSnapshot}.
 */
public final class StateSnapshotBuffer {
    private final @NotNull StateSnapshotWriter writer;

    private @Nullable SnapshotSubject subject;
    private boolean captured;

    private int tick;
    private long stateHash;
    private boolean hashed;

    private int sharedLength;

    /**
     * Creates a {@link StateSnapshotBuffer} instance without capture.
     */
    public StateSnapshotBuffer() {
        this.writer = new StateSnapshotWriter();

        this.subject  = null;
        this.captured = false;

        this.tick      = 0;
        this.stateHash = 0L;
        this.hashed    = false;

        this.sharedLength = 0;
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
     * @return the number of bytes of the captured shared state and local section, {@code 0} without capture
     */
    public int getSize() {
        return this.writer.getLength();
    }

    /**
     * @return the number of bytes of the captured local section, {@code 0} without capture
     */
    public int getLocalSize() {
        return this.writer.getLength() - this.sharedLength;
    }

    /**
     * @return the number of bytes of the array that holds the captured values, at least {@link #getSize()}
     */
    public int getCapacity() {
        return this.writer.getBuffer().length;
    }


    /**
     * Captures the state of a game between two ticks into the buffer, replacing the previous capture. Every part writes its values.
     *
     * @param game   the game
     * @param hashed {@code true} to keep the state hash, {@code false} to compute none
     * @throws IllegalStateException if a part of the game cannot write its state or the scratch slot of a pool is held
     */
    public void capture(@NotNull SnapshotSubject game, boolean hashed) {
        this.capture(game, hashed, null, null);
    }

    /**
     * Captures the state of a game between two ticks into the buffer, replacing the previous capture. A shared part with the same revision in
     * the reference capture is copied from it ({@link StateSnapshotWriter#writePart}). A reference that is this buffer or holds no capture of
     * this game is ignored.
     *
     * @param game      the game
     * @param hashed    {@code true} to keep the state hash, {@code false} to compute none
     * @param reference an earlier capture of the game, or {@code null} to let every part write its values
     * @param listener  the listener of the shared parts, or {@code null} for none
     * @throws IllegalStateException if a part of the game cannot write its state or the scratch slot of a pool is held
     */
    public void capture(@NotNull SnapshotSubject game, boolean hashed,
                        @Nullable StateSnapshotBuffer reference, @Nullable SnapshotPartListener listener) {
        StateSnapshotWriter referenceWriter = reference != null && reference != this && reference.captured && reference.subject == game
                                              ? reference.writer
                                              : null;

        this.captured = false;
        this.hashed   = false;
        this.subject  = game;
        this.writer.reset(game.getTypes(), referenceWriter, listener);

        game.writeSnapshot(this.writer);

        this.sharedLength = this.writer.getLength();

        game.writeLocalSnapshot(this.writer);

        this.tick      = game.getTick();
        this.stateHash = hashed ? game.computeStateHash() : 0L;
        this.hashed    = hashed;
        this.captured  = true;
    }

    /**
     * Restores the capture into a game created from the definition and the setup of the captured game, replacing its shared state and local
     * section, then rebuilds the remaining local state. The buffer keeps its capture.
     * <p>
     * A checked restore checks the state hash as {@link StateSnapshot#restore} does and needs a capture with the hash ({@link #isHashed()}). An
     * unchecked restore computes no state hash.
     *
     * @param game    the game
     * @param checked {@code true} to check the restored state against the captured state hash, {@code false} to compute none
     * @throws IOException           if the values do not fit the game, or a checked restore does not reach the captured state hash
     * @throws IllegalStateException if the buffer holds no capture, a checked capture has no hash, a part cannot read its state or the rebuild changed the hash
     */
    public void restore(@NotNull SnapshotSubject game, boolean checked) throws IOException {
        this.restoreParts(game, checked, true);
    }

    /**
     * Restores the shared state of the capture as {@link #restore(SnapshotSubject, boolean)} does, without reading the local section.
     *
     * @param game    the game
     * @param checked {@code true} to check the restored state against the captured state hash, {@code false} to compute none
     * @throws IOException           if the values do not fit the game, or a checked restore does not reach the captured state hash
     * @throws IllegalStateException if the buffer holds no capture, a checked capture has no hash, a part cannot read its state or the rebuild changed the hash
     */
    public void restoreShared(@NotNull SnapshotSubject game, boolean checked) throws IOException {
        this.restoreParts(game, checked, false);
    }

    /**
     * Reads the shared state, checked on request, then the local section on request, and rebuilds the game's local state.
     */
    private void restoreParts(@NotNull SnapshotSubject game, boolean checked, boolean local) throws IOException {
        if (!this.captured) {
            throw Exceptions.newIllegalStateException("The state snapshot buffer holds no capture.");
        }

        if (checked && !this.hashed) {
            throw Exceptions.newIllegalStateException("The state snapshot buffer holds no capture with the state hash.");
        }

        byte[] values = this.writer.getBuffer();

        StateSnapshot.readValues(game, values, 0, this.sharedLength);

        if (checked) {
            StateSnapshot.checkStateHash(game, this.stateHash);
        }

        if (local) {
            StateSnapshot.readLocalValues(game, values, this.sharedLength, this.writer.getLength() - this.sharedLength);
        }

        if (checked) {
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

        byte[] values = this.writer.getBuffer();

        return new StateSnapshot(this.tick, this.stateHash, Arrays.copyOf(values, this.sharedLength),
                                 Arrays.copyOfRange(values, this.sharedLength, this.writer.getLength()));
    }
}
