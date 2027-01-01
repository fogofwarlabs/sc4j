package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.work.ComputeLane;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader.PartMatch;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.function.LongSupplier;

/**
 * Holds the state of one game between two ticks like a {@link StateSnapshot}, in arrays that every capture reuses and grows when needed.
 * <p>
 * A capture keeps the game's state hash on request, and a checked restore compares against it. The shared state and the local section are
 * kept apart: {@link #restore(SnapshotSubject, boolean)} reads both, {@link #restoreShared} reads the shared state only. Either way the game then
 * rebuilds its remaining local state ({@link LocalStateRebuilder}).
 * <p>
 * A capture keeps the frame of the shared state, the values the game writes outside its parts, apart from the parts
 * ({@link StateSnapshotWriter#writePart}): each part is written into an array and a table of constant arrays of its own. The frame with each
 * part at its place holds the values one writer would write, and a restore reads each part from its own values
 * ({@link StateSnapshotReader#readPart}). The parts are written in part order: a part that cannot be written concurrently
 * ({@link SnapshotContributor#canCaptureConcurrently()}) is written alone, after every part before it and before every part after it, and the
 * other parts between two such parts are written as one batch. If parts fail, the failure of the lowest part index is thrown.
 * <p>
 * A capture may name a compute lane: a batch of two or more parts then runs through the lane ({@link ComputeLane#forEachIndex}), each part on
 * any thread of the lane, the capturing thread included. Without a lane, for a batch of one part and when the lane's scope is closed, the parts
 * run in part order on the capturing thread. Either way the capture holds the same values.
 * <p>
 * A capture may name a reference capture of the same game: a part whose revision did not change since then is copied from it
 * ({@link SnapshotContributor#getSnapshotRevision()}).
 * <p>
 * A capture keeps the constant arrays of the game ({@link StateSnapshotWriter#writeConstantBytes}) by reference; its size counts their entries,
 * not their bytes ({@link #getSize()}), and {@link #toSnapshot()} writes their bytes into the snapshot.
 * <p>
 * A buffer reads its clock before and after each part write and gives the difference to the listener of a capture; a buffer without clock
 * gives {@code 0}.
 * <p>
 * A buffer is mutable and not thread-safe; {@link #toSnapshot()} copies its capture into an immutable {@link StateSnapshot}.
 */
public final class StateSnapshotBuffer {
    /**
     * Holds one part of the capture: the writer of its values, which every capture reuses, and what its last write left. A part written on a
     * compute thread changes only its own slot.
     */
    private static final class PartSlot {
        private final @NotNull StateSnapshotWriter writer;

        private @Nullable StateSnapshotWriter copySource;
        private long nanos;
        private boolean copied;
        private @Nullable Throwable failure;

        private PartSlot() {
            this.writer = new StateSnapshotWriter(new SnapshotConstants());

            this.copySource = null;
            this.nanos      = 0L;
            this.copied     = false;
            this.failure    = null;
        }

        /**
         * @return the writer of the part's values
         */
        private @NotNull StateSnapshotWriter getWriter() {
            return this.writer;
        }

        /**
         * @return the time the last write of the part took, in nanoseconds
         */
        private long getNanos() {
            return this.nanos;
        }

        /**
         * @return {@code true} if the last write copied the part from a reference capture, {@code false} otherwise
         */
        private boolean isCopied() {
            return this.copied;
        }


        /**
         * Resets the writer for a part and clears the kept failure. The next write copies the part from the copy source, or lets the part write
         * its values if there is none.
         *
         * @param types      the content of the game the next values are written from
         * @param copySource the writer of the part in the reference capture, or {@code null} if the part is to be written
         */
        private void reset(@NotNull TypeResolver types, @Nullable StateSnapshotWriter copySource) {
            this.writer.resetPart(types);

            this.copySource = copySource;
            this.failure    = null;
        }

        /**
         * Clears the copy source once the parts of the capture are written.
         */
        private void clearCopySource() {
            this.copySource = null;
        }

        /**
         * Writes the part into the writer, or copies it from the copy source, and keeps the time and any failure. Changes only this slot, so the
         * parts of a batch can be written on different threads; it never throws.
         *
         * @param part  the recorded part
         * @param clock the clock of the write time, in nanoseconds
         */
        private void write(@NotNull SnapshotContributor part, @NotNull LongSupplier clock) {
            StateSnapshotWriter source = this.copySource;
            long start = clock.getAsLong();

            try {
                if (source != null) {
                    this.writer.copyPart(source);
                } else {
                    part.writeSnapshot(this.writer);
                }
            } catch (Throwable failure) {
                this.failure = failure;
            }

            this.nanos  = clock.getAsLong() - start;
            this.copied = source != null;
        }

        /**
         * Returns the failure of the last write and clears it.
         *
         * @return the failure of the last write, or {@code null} if it wrote the part
         */
        private @Nullable Throwable takeFailure() {
            Throwable failure = this.failure;

            this.failure = null;

            return failure;
        }
    }

    /**
     * Returns the writer of a part in the reference capture if it holds the part at the same index with the same tracked revision, or
     * {@code null} if the part is to be written.
     */
    private static @Nullable StateSnapshotWriter findCopySource(@Nullable StateSnapshotBuffer reference, int index,
                                                                @NotNull SnapshotContributor part, long revision) {
        if (reference == null || revision == SnapshotContributor.UNTRACKED_REVISION || index >= reference.partTable.getCount()) {
            return null;
        }

        SnapshotPartTable referenceParts = reference.partTable;

        if (referenceParts.getPart(index) != part || referenceParts.getRevision(index) != revision) {
            return null;
        }

        return reference.slots[index].getWriter();
    }

    /**
     * Returns the constant table of a writer of the buffer, which every writer of the buffer has.
     */
    private static @NotNull SnapshotConstants requireConstants(@NotNull StateSnapshotWriter writer) {
        SnapshotConstants constants = writer.findConstants();

        if (constants == null) {
            throw Exceptions.newIllegalStateException("The snapshot writer keeps no constant arrays by reference.");
        }

        return constants;
    }

    private static final @NotNull LongSupplier NO_CLOCK = () -> 0L;

    private final @NotNull LongSupplier clock;

    private final @NotNull SnapshotPartTable partTable;
    private final @NotNull StateSnapshotWriter frame;
    private @NotNull PartSlot @NotNull [] slots;
    private final @NotNull StateSnapshotWriter local;

    private int @NotNull [] concurrentParts;

    private @Nullable SnapshotSubject subject;
    private boolean captured;

    private int tick;
    private long stateHash;
    private boolean hashed;

    private int sharedSize;

    /**
     * Creates a {@link StateSnapshotBuffer} instance without capture and without clock: its part write times are {@code 0}.
     */
    public StateSnapshotBuffer() {
        this(NO_CLOCK);
    }

    /**
     * Creates a {@link StateSnapshotBuffer} instance without capture whose part write times come from a clock.
     *
     * @param clock the clock of the part write times, in nanoseconds, such as {@code System::nanoTime}
     */
    public StateSnapshotBuffer(@NotNull LongSupplier clock) {
        this.clock = clock;

        this.partTable = new SnapshotPartTable();
        this.frame     = StateSnapshotWriter.createFrameWriter(new SnapshotConstants(), this.partTable);
        this.slots     = new PartSlot[0];
        this.local     = new StateSnapshotWriter(new SnapshotConstants());

        this.concurrentParts = new int[0];

        this.subject  = null;
        this.captured = false;

        this.tick      = 0;
        this.stateHash = 0L;
        this.hashed    = false;

        this.sharedSize = 0;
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
     * @return the number of bytes of the captured shared state and local section, a constant array counted by its entry, {@code 0} without capture
     */
    public int getSize() {
        return this.captured ? this.sharedSize + this.local.getLength() : 0;
    }

    /**
     * @return the number of bytes of the captured local section, {@code 0} without capture
     */
    public int getLocalSize() {
        return this.captured ? this.local.getLength() : 0;
    }

    /**
     * @return the number of bytes of the arrays that hold the captured values, at least {@link #getSize()}
     */
    public int getCapacity() {
        int capacity = this.frame.getBuffer().length + this.local.getBuffer().length;

        for (PartSlot slot : this.slots) {
            capacity += slot.getWriter().getBuffer().length;
        }

        return capacity;
    }

    /**
     * @return the parts the frame of the capture recorded and the offsets they go at
     */
    @NotNull SnapshotPartTable getPartTable() {
        return this.partTable;
    }

    /**
     * @return the writer of the frame of the capture, the values outside every part
     */
    @NotNull StateSnapshotWriter getFrame() {
        return this.frame;
    }

    /**
     * Returns the writer that holds the values of a part of the capture.
     *
     * @param index the index of the part in the capture's part order
     * @return the writer of the part
     */
    @NotNull StateSnapshotWriter getPartWriter(int index) {
        return this.slots[index].getWriter();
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
     * the reference capture is copied from it. A reference that is this buffer or holds no capture of this game is ignored. Once every part is
     * in the capture, the listener learns of each part in part order, then the game writes its local section.
     * <p>
     * A failed capture leaves the buffer without capture.
     *
     * @param game      the game
     * @param hashed    {@code true} to keep the state hash, {@code false} to compute none
     * @param reference an earlier capture of the game, or {@code null} to let every part write its values
     * @param listener  the listener of the shared parts, or {@code null} for none
     * @throws IllegalStateException if a part of the game cannot write its state or the scratch slot of a pool is held
     */
    public void capture(@NotNull SnapshotSubject game, boolean hashed,
                        @Nullable StateSnapshotBuffer reference, @Nullable SnapshotPartListener listener) {
        this.capture(game, hashed, reference, listener, null);
    }

    /**
     * Captures the state of a game between two ticks into the buffer, replacing the previous capture, as the capture without compute lane does,
     * and writes each batch of two or more parts that can be written concurrently through a compute lane. The listener still learns of the
     * parts in part order on the calling thread, once every part is in the capture.
     * <p>
     * A failed capture leaves the buffer without capture.
     *
     * @param game      the game
     * @param hashed    {@code true} to keep the state hash, {@code false} to compute none
     * @param reference an earlier capture of the game, or {@code null} to let every part write its values
     * @param listener  the listener of the shared parts, or {@code null} for none
     * @param compute   the compute lane of the batches, or {@code null} to write every part on the calling thread
     * @throws IllegalStateException if a part of the game cannot write its state or the scratch slot of a pool is held
     */
    public void capture(@NotNull SnapshotSubject game, boolean hashed,
                        @Nullable StateSnapshotBuffer reference, @Nullable SnapshotPartListener listener, @Nullable ComputeLane compute) {
        StateSnapshotBuffer source = reference != null && reference != this && reference.captured && reference.subject == game ? reference : null;
        TypeResolver types = game.getTypes();

        this.captured = false;
        this.hashed   = false;
        this.subject  = game;

        this.partTable.clear();
        this.frame.reset(types);

        game.writeSnapshot(this.frame);

        int partCount = this.partTable.getCount();
        int sharedSize = this.frame.getLength();

        this.writeParts(types, source, compute);

        for (int index = 0; index < partCount; index++) {
            sharedSize += this.slots[index].getWriter().getLength();
        }

        if (listener != null) {
            for (int index = 0; index < partCount; index++) {
                PartSlot slot = this.slots[index];

                listener.onPartWritten(index, this.partTable.getPart(index), slot.getWriter().getLength(), slot.getNanos(), slot.isCopied());
            }
        }

        this.local.reset(types);

        game.writeLocalSnapshot(this.local);

        this.sharedSize = sharedSize;
        this.tick       = game.getTick();
        this.stateHash  = hashed ? game.computeStateHash() : 0L;
        this.hashed     = hashed;
        this.captured   = true;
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
     * @throws IllegalStateException if the buffer holds no capture, a checked restore finds no captured hash, a part cannot read its state or the rebuild changed the hash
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
     * @throws IllegalStateException if the buffer holds no capture, a checked restore finds no captured hash, a part cannot read its state or the rebuild changed the hash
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

        PartMatch partMatch = game == this.subject ? PartMatch.SAME_OBJECTS : PartMatch.SAME_CLASSES;
        StateSnapshotReader reader = StateSnapshotReader.createCaptureReader(game.getTypes(), StateSnapshot.listPlayers(game), this, partMatch);

        StateSnapshot.readValues(game, reader);

        if (checked) {
            StateSnapshot.checkStateHash(game, this.stateHash);
        }

        if (local) {
            StateSnapshot.readLocalValues(game, this.local.getBuffer(), 0, this.local.getLength(), this.local.findConstants());
        }

        if (checked) {
            game.rebuildLocalState(this.stateHash);
        } else {
            game.rebuildLocalState();
        }
    }

    /**
     * Creates an immutable snapshot of the capture: the frame with each part at its place, and the local section, each constant array written
     * with its bytes.
     *
     * @return the created {@link StateSnapshot} instance
     * @throws IllegalStateException if the buffer holds no capture with the game's state hash
     */
    public @NotNull StateSnapshot toSnapshot() {
        if (!this.captured || !this.hashed) {
            throw Exceptions.newIllegalStateException("The state snapshot buffer holds no capture with the state hash.");
        }

        StateSnapshotWriter frameWriter = this.frame;
        SnapshotConstants frameConstants = requireConstants(frameWriter);
        byte[] frameValues = frameWriter.getBuffer();
        int partCount = this.partTable.getCount();
        int length = frameConstants.getInlineLength(0, frameWriter.getLength());

        for (int index = 0; index < partCount; index++) {
            StateSnapshotWriter partWriter = this.slots[index].getWriter();

            length += requireConstants(partWriter).getInlineLength(0, partWriter.getLength());
        }

        byte[] values = new byte[length];
        int position = 0;
        int written = 0;

        for (int index = 0; index < partCount; index++) {
            StateSnapshotWriter partWriter = this.slots[index].getWriter();
            int offset = this.partTable.getOffset(index);

            written  = frameConstants.writeInline(frameValues, position, offset, values, written);
            written  = requireConstants(partWriter).writeInline(partWriter.getBuffer(), 0, partWriter.getLength(), values, written);
            position = offset;
        }

        frameConstants.writeInline(frameValues, position, frameWriter.getLength(), values, written);

        byte[] localValues = requireConstants(this.local).toInlineArray(this.local.getBuffer(), 0, this.local.getLength());

        return new StateSnapshot(this.tick, this.stateHash, values, localValues);
    }

    /**
     * Writes the recorded parts of the frame into their writers in part order. The parts copied from the reference capture and the parts that
     * can be written concurrently are written in batches through {@link #writeConcurrentParts}; each other part is written alone, once the
     * batch before it is written. Throws the failure of the lowest part index, if any.
     */
    private void writeParts(@NotNull TypeResolver types, @Nullable StateSnapshotBuffer reference, @Nullable ComputeLane compute) {
        int partCount = this.partTable.getCount();
        int batchStart = 0;
        int concurrentCount = 0;

        this.ensurePartCapacity(partCount);

        try {
            for (int index = 0; index < partCount; index++) {
                SnapshotContributor part = this.partTable.getPart(index);
                StateSnapshotWriter source = findCopySource(reference, index, part, this.partTable.getRevision(index));

                this.slots[index].reset(types, source);

                if (source != null || part.canCaptureConcurrently()) {
                    this.concurrentParts[concurrentCount] = index;
                    concurrentCount++;
                } else {
                    this.writeConcurrentParts(batchStart, concurrentCount, compute);
                    this.writePart(index);

                    batchStart = concurrentCount;
                }
            }

            this.writeConcurrentParts(batchStart, concurrentCount, compute);
        } finally {
            for (int index = 0; index < partCount; index++) {
                this.slots[index].clearCopySource();
            }
        }

        this.throwFirstFailure(partCount);
    }

    /**
     * Writes one batch of the parts listed in the concurrent parts, from a start position to an end position in the list. With a compute lane,
     * a batch of two or more parts runs through it: each part on any thread of the lane, the calling thread included. The lane returns once every
     * part ended, and its join makes what each part kept in its own slot (its writer, time, copy flag and failure) visible to the calling thread.
     * Without a lane, for a batch of one part and when the lane's scope is closed, the parts run in index order on the calling thread.
     */
    private void writeConcurrentParts(int start, int end, @Nullable ComputeLane compute) {
        int count = end - start;

        if (compute != null && count >= 2) {
            try {
                compute.forEachIndex(count, position -> this.writePart(this.concurrentParts[start + position]));

                return;
            } catch (IllegalStateException exception) {
                // The lane's scope is closed: the lane ran no part, as a part never throws.
            }
        }

        for (int position = start; position < end; position++) {
            this.writePart(this.concurrentParts[position]);
        }
    }

    /**
     * Writes one recorded part into the writer of its slot, or copies it from its copy source ({@link PartSlot#write}); it never throws.
     */
    private void writePart(int index) {
        this.slots[index].write(this.partTable.getPart(index), this.clock);
    }

    /**
     * Throws the failure of the lowest part index, if any, with the failures of the other parts as suppressed exceptions, and clears every kept
     * failure.
     */
    private void throwFirstFailure(int partCount) {
        Throwable first = null;
        int firstIndex = 0;

        for (int index = 0; index < partCount; index++) {
            Throwable failure = this.slots[index].takeFailure();

            if (failure != null) {
                if (first == null) {
                    first      = failure;
                    firstIndex = index;
                } else {
                    first.addSuppressed(failure);
                }
            }
        }

        if (first instanceof RuntimeException exception) {
            throw exception;
        }

        if (first instanceof Error error) {
            throw error;
        }

        if (first != null) {
            throw Exceptions.newIllegalStateException(first, "The part {0} of the game failed to write its state.", firstIndex);
        }
    }

    /**
     * Grows the part slots and the list of concurrent parts to hold a number of parts.
     */
    private void ensurePartCapacity(int partCount) {
        int previousCapacity = this.slots.length;

        if (partCount <= previousCapacity) {
            return;
        }

        int capacity = Math.max(partCount, previousCapacity * 2);

        this.slots           = Arrays.copyOf(this.slots, capacity);
        this.concurrentParts = Arrays.copyOf(this.concurrentParts, capacity);

        for (int index = previousCapacity; index < capacity; index++) {
            this.slots[index] = new PartSlot();
        }
    }
}
