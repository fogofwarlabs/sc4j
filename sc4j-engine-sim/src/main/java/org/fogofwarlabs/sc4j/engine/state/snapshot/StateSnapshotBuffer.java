package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;

/**
 * Holds the state of one game between two ticks like a {@link StateSnapshot}, in an array that every capture reuses: a capture overwrites the
 * previous one and grows the array only when the state needs more room. A rollback timeline captures into the buffers of the snapshots it
 * released without allocating a new array each time.
 * <p>
 * A capture keeps the game's state hash when asked; a capture without it computes no state hash. A restore checks the restored state against
 * the captured state hash when asked, as the restore of a {@link StateSnapshot} always does, which needs a capture with the hash; an unchecked
 * restore computes no state hash.
 * <p>
 * The buffer keeps the two parts of a capture apart: the shared state, which the state hash covers, and the local section, this machine's own
 * local state ({@link SnapshotSubject#writeLocalSnapshot}). A restore reads both ({@link #restore(SnapshotSubject, boolean)}); a restore of the
 * shared part keeps this machine's local state as it is ({@link #restoreShared}). Either way the game then brings the local state outside the
 * local section in line with the read state ({@link LocalStateRebuilder}).
 * <p>
 * A capture may name a reference capture of the same game, such as the previous one of a timeline: a part whose revision did not change since
 * the reference capture is copied from there instead of written again ({@link SnapshotContributor#getSnapshotRevision()}), with the same bytes.
 * A {@link SnapshotPartListener} hears every part of a capture.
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

        this.subject      = null;
        this.captured     = false;
        this.tick         = 0;
        this.stateHash    = 0L;
        this.hashed       = false;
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
     * @return the number of bytes of the captured values, the shared state and the local section, {@code 0} without capture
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
     * @return the number of bytes of the array that holds the captured values, at least {@link #getSize()}: the array grows when a capture needs more
     */
    public int getCapacity() {
        return this.writer.getBuffer().length;
    }


    /**
     * Captures the state of a game between two ticks into the buffer, replacing the previous capture: the shared state, then the local section.
     * The capture keeps the game's state hash if asked. Every part writes its values.
     *
     * @param game   the game
     * @param hashed {@code true} to keep the state hash, {@code false} to compute none
     * @throws IllegalStateException if a system of the game contributes to the state hash but writes no snapshot, a system cannot write its state in this game ({@link SnapshotContributor#canSnapshot()}), or the scratch slot of a pool is held ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#acquireScratch()})
     */
    public void capture(@NotNull SnapshotSubject game, boolean hashed) {
        this.capture(game, hashed, null, null);
    }

    /**
     * Captures the state of a game between two ticks into the buffer, replacing the previous capture: the shared state, then the local section.
     * The capture keeps the game's state hash if asked. A part of the shared state that the reference capture holds with the revision the part has
     * now is copied from it ({@link StateSnapshotWriter#writePart}); a reference that holds no capture of this game, or is this buffer, gives none.
     * The listener hears every part of the shared state.
     *
     * @param game      the game
     * @param hashed    {@code true} to keep the state hash, {@code false} to compute none
     * @param reference an earlier capture of the game, or {@code null} to let every part write its values
     * @param listener  the listener of the parts, or {@code null} for none
     * @throws IllegalStateException if a system of the game contributes to the state hash but writes no snapshot, a system cannot write its state in this game ({@link SnapshotContributor#canSnapshot()}), or the scratch slot of a pool is held ({@link org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool#acquireScratch()})
     */
    public void capture(@NotNull SnapshotSubject game, boolean hashed, @Nullable StateSnapshotBuffer reference, @Nullable SnapshotPartListener listener) {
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
     * Restores the capture into a game created from the definition and the setup of the captured game, replacing its state: the shared state,
     * then the local section; the buffer keeps its capture. Once both are read, the game brings the local state outside the local section in line
     * with the read state.
     * <p>
     * A checked restore does what {@link StateSnapshot#restore} does: it checks that the read shared state reaches the captured state hash, which
     * needs a capture with the hash ({@link #isHashed()}), and that bringing the local state in line keeps it
     * ({@link SnapshotSubject#rebuildLocalState(long)}). An unchecked restore computes no state hash
     * ({@link SnapshotSubject#rebuildLocalState()}).
     *
     * @param game    the game
     * @param checked {@code true} to check the restored state against the captured state hash, {@code false} to compute none
     * @throws IOException           if the values do not fit the game, or a checked restore does not reach the captured state hash
     * @throws IllegalStateException if the buffer holds no capture, a checked restore's capture has no state hash, a system of the game contributes to the state hash but reads no snapshot, a system cannot read its state in this game ({@link SnapshotContributor#canSnapshot()}), or bringing the local state in line changed the state hash of a checked restore
     */
    public void restore(@NotNull SnapshotSubject game, boolean checked) throws IOException {
        this.restoreParts(game, checked, true);
    }

    /**
     * Restores the shared state of the capture into a game created from the definition and the setup of the captured game, replacing its shared
     * state and keeping this machine's local state as it is: the local section stays unread. Once the values are read, the game brings the local
     * state outside the local section in line with the read state, checked as {@link #restore(SnapshotSubject, boolean)} checks.
     *
     * @param game    the game
     * @param checked {@code true} to check the restored state against the captured state hash, {@code false} to compute none
     * @throws IOException           if the values do not fit the game, or a checked restore does not reach the captured state hash
     * @throws IllegalStateException if the buffer holds no capture, a checked restore's capture has no state hash, a system of the game contributes to the state hash but reads no snapshot, a system cannot read its state in this game ({@link SnapshotContributor#canSnapshot()}), or bringing the local state in line changed the state hash of a checked restore
     */
    public void restoreShared(@NotNull SnapshotSubject game, boolean checked) throws IOException {
        this.restoreParts(game, checked, false);
    }

    /**
     * Reads the shared state of the capture, checked if asked, then the local section if asked, and lets the game bring its local state in line.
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
