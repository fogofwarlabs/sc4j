package org.fogofwarlabs.sc4j.engine.state.snapshot;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.content.type.TypeResolver;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Records the per-tick machine inputs of one game ({@link MachineInputSource}); a repeated run of a tick reads the values of its first run.
 * Each run of a tick is prepared with the frontier, the first tick that did not run since the last drop of the course
 * ({@link Simulation#getFrontierTick()}):
 * <ul>
 *     <li>a run of the frontier or a later tick is a first run: the record applies the live values kept at the last restore, if any, and
 *     captures the values of every source as the tick's frame;</li>
 *     <li>a run of an earlier tick is a repeated run: the record applies the tick's frame.</li>
 * </ul>
 * A restore keeps the current live values unless they are already kept, and {@link #applyLiveValues()} applies them again after repeated runs.
 * A drop of the course drops the frames from the game's tick on; a confirmation drops the frames below the confirmed ticks.
 * <p>
 * Each frame is coded against the frame before it: its length, then alternating runs of equal and new bytes. The oldest kept frame is coded
 * against no frame.
 * <p>
 * The sources are the game's systems that are {@link MachineInputSource}s, in registration order, then those added before the first regular
 * tick ({@link #addSource}). The record is not thread-safe.
 */
public final class MachineInputRecord {
    /**
     * The fewest equal bytes that end a run of new bytes.
     */
    private static final int MINIMUM_EQUAL_RUN = 4;
    /**
     * The first capacity of the byte arrays and the frame offsets.
     */
    private static final int INITIAL_CAPACITY = 64;

    /**
     * Codes values against previous values at an offset of a target: the length, then alternating runs of equal bytes (their count) and of new
     * bytes (their count and the bytes), starting with a run of equal bytes.
     *
     * @return the offset after the coded values
     */
    private static int encode(byte @NotNull [] target, int offset,
                              byte @NotNull [] values, int length,
                              byte @NotNull [] previous, int previousLength) {
        int end = writeVarint(target, offset, length);
        int index = 0;

        while (index < length) {
            int equal = countEqual(values, length, previous, previousLength, index);

            end = writeVarint(target, end, equal);
            index += equal;

            if (index >= length) {
                break;
            }

            int literal = countLiteral(values, length, previous, previousLength, index);

            end = writeVarint(target, end, literal);
            System.arraycopy(values, index, target, end, literal);
            end += literal;
            index += literal;
        }

        return end;
    }

    /**
     * Counts the bytes {@link #encode} writes for values coded against previous values.
     */
    private static int encodedLength(byte @NotNull [] values, int length, byte @NotNull [] previous, int previousLength) {
        int size = varintLength(length);
        int index = 0;

        while (index < length) {
            int equal = countEqual(values, length, previous, previousLength, index);

            size += varintLength(equal);
            index += equal;

            if (index >= length) {
                break;
            }

            int literal = countLiteral(values, length, previous, previousLength, index);

            size += varintLength(literal) + literal;
            index += literal;
        }

        return size;
    }

    /**
     * Counts the bytes from an index on that equal the previous values.
     */
    private static int countEqual(byte @NotNull [] values, int length, byte @NotNull [] previous, int previousLength, int index) {
        int end = Math.min(length, previousLength);
        int count = 0;

        while (index + count < end && values[index + count] == previous[index + count]) {
            count++;
        }

        return count;
    }

    /**
     * Counts the new bytes from an index on: up to the end of the values or to the next run of at least {@link #MINIMUM_EQUAL_RUN} equal bytes.
     */
    private static int countLiteral(byte @NotNull [] values, int length, byte @NotNull [] previous, int previousLength, int index) {
        int count = 1;

        while (index + count < length) {
            int equal = countEqual(values, length, previous, previousLength, index + count);

            if (equal >= MINIMUM_EQUAL_RUN || index + count + equal == length) {
                break;
            }

            count += equal + 1;
        }

        return count;
    }

    /**
     * Writes one unsigned variable-length value, seven bits per byte with the high bit set on every byte but the last.
     *
     * @return the offset after the value
     */
    private static int writeVarint(byte @NotNull [] target, int offset, int value) {
        int end = offset;
        int rest = value;

        while ((rest & ~0x7F) != 0) {
            target[end++] = (byte) (rest & 0x7F | 0x80);
            rest >>>= 7;
        }

        target[end++] = (byte) rest;

        return end;
    }

    /**
     * Counts the bytes of one value as {@link #writeVarint} writes it.
     */
    private static int varintLength(int value) {
        int length = 1;
        int rest = value >>> 7;

        while (rest != 0) {
            length++;
            rest >>>= 7;
        }

        return length;
    }

    /**
     * Returns an array of at least a capacity that holds the first values of an array, the array itself if it is large enough.
     */
    private static byte @NotNull [] ensureCapacity(byte @NotNull [] values, int capacity, int keptLength) {
        if (values.length >= capacity) {
            return values;
        }

        byte[] grown = new byte[Math.max(capacity, values.length * 2)];

        System.arraycopy(values, 0, grown, 0, keptLength);

        return grown;
    }

    /**
     * Returns an array of at least a capacity that holds the values of an array, the array itself if it is large enough.
     */
    private static int @NotNull [] ensureCapacity(int @NotNull [] values, int capacity) {
        if (values.length >= capacity) {
            return values;
        }

        return Arrays.copyOf(values, Math.max(capacity, values.length * 2));
    }


    private final @NotNull TypeResolver types;
    private final @NotNull List<@NotNull MachineInputSource> sources;

    private final @NotNull StateSnapshotWriter writer;
    private final @NotNull StateSnapshotReader reader;

    private byte @NotNull [] data;
    private byte @NotNull [] spareData;
    private int dataLength;
    private int @NotNull [] frameOffsets;
    private int frameCount;
    private int firstTick;

    private byte @NotNull [] lastValues;
    private int lastLength;

    private byte @NotNull [] cursorValues;
    private int cursorLength;
    private int cursorFrame;
    private int readOffset;

    private byte @NotNull [] liveValues;
    private int liveLength;
    private boolean liveKept;
    private boolean liveApplied;

    private boolean started;

    /**
     * Creates a {@link MachineInputRecord} instance without frames.
     *
     * @param types   the content of the game, whose type references the values name
     * @param players the players of the game, by slot index
     * @param sources the sources of the game's systems, in registration order
     */
    @ApiStatus.Internal
    public MachineInputRecord(@NotNull TypeResolver types, @NotNull List<@NotNull Player> players,
                              @NotNull List<@NotNull MachineInputSource> sources) {
        this.types   = types;
        this.sources = new ArrayList<>(sources);

        this.writer = new StateSnapshotWriter();
        this.reader = new StateSnapshotReader(types, players, new byte[0], 0);

        this.data         = new byte[INITIAL_CAPACITY];
        this.spareData    = new byte[INITIAL_CAPACITY];
        this.dataLength   = 0;
        this.frameOffsets = new int[INITIAL_CAPACITY];
        this.frameCount   = 0;
        this.firstTick    = 0;

        this.lastValues = new byte[INITIAL_CAPACITY];
        this.lastLength = 0;

        this.cursorValues = new byte[INITIAL_CAPACITY];
        this.cursorLength = 0;
        this.cursorFrame  = -1;
        this.readOffset   = 0;

        this.liveValues  = new byte[INITIAL_CAPACITY];
        this.liveLength  = 0;
        this.liveKept    = false;
        this.liveApplied = false;

        this.started = false;
    }

    /**
     * @return the sources, in the order their values are captured and applied
     */
    public @NotNull List<@NotNull MachineInputSource> getSources() {
        return List.copyOf(this.sources);
    }

    /**
     * @return the number of kept frames
     */
    public int getFrameCount() {
        return this.frameCount;
    }

    /**
     * @return the number of bytes of the coded kept frames
     */
    public int getFrameBytes() {
        return this.dataLength;
    }

    /**
     * @return {@code true} if a restore kept the live values for the next first run, {@code false} otherwise
     */
    public boolean isLiveKept() {
        return this.liveKept;
    }


    /**
     * Adds a source that is not a system of the game, such as a part of the game's session, after the systems' sources.
     *
     * @param source the source
     * @throws IllegalStateException if a regular tick ran
     */
    public void addSource(@NotNull MachineInputSource source) {
        if (this.started) {
            throw Exceptions.newIllegalStateException("The machine input record takes its sources before the first regular tick.");
        }

        this.sources.add(source);
    }

    /**
     * Prepares a run of a tick: applies the kept live values and captures the frame at a first run, or applies the tick's frame at a repeated
     * run. A first run past the frontier drops every frame first. A repeated run of a tick without kept frame applies nothing.
     *
     * @param tick         the tick that runs
     * @param frontierTick the first tick that did not run since the last drop of the course
     */
    @ApiStatus.Internal
    public void prepare(int tick, int frontierTick) {
        this.started = true;

        if (this.liveApplied) {
            this.keepLiveValues();
        }

        if (tick < frontierTick) {
            int frame = tick - this.firstTick;

            if (frame >= 0 && frame < this.frameCount) {
                this.decodeFrame(frame);
                this.applyValues(this.cursorValues, this.cursorLength);
            }

            return;
        }

        if (this.liveKept) {
            this.liveKept = false;

            this.applyValues(this.liveValues, this.liveLength);
        }

        if (tick > frontierTick) {
            this.dropFrames();
        }

        if (!this.sources.isEmpty()) {
            this.captureFrame(tick);
        }
    }

    /**
     * Keeps the live values of every source for the next first run, unless they are kept already and not applied since.
     */
    @ApiStatus.Internal
    public void onRestore() {
        if (this.sources.isEmpty() || (this.liveKept && !this.liveApplied)) {
            return;
        }

        this.keepLiveValues();
    }

    /**
     * Applies the live values a restore kept, after repeated runs. The next run or restore keeps the current values as the live values. Does
     * nothing unless live values are kept and not applied yet.
     */
    @ApiStatus.Internal
    public void applyLiveValues() {
        if (!this.liveKept || this.liveApplied) {
            return;
        }

        this.applyValues(this.liveValues, this.liveLength);

        this.liveApplied = true;
    }

    /**
     * Copies the live values of every source, for {@link #setValues}.
     *
     * @return the values
     */
    @ApiStatus.Internal
    public byte @NotNull [] copyValues() {
        this.captureValues();

        return Arrays.copyOf(this.writer.getBuffer(), this.writer.getLength());
    }

    /**
     * Sets the live values of every source and drops live values a restore kept.
     *
     * @param values the values ({@link #copyValues()})
     */
    @ApiStatus.Internal
    public void setValues(byte @NotNull [] values) {
        this.liveKept    = false;
        this.liveApplied = false;

        this.applyValues(values, values.length);
    }

    /**
     * Drops the frames from a tick on.
     *
     * @param tick the game's tick, the first tick of the new course
     */
    @ApiStatus.Internal
    public void dropCourse(int tick) {
        int kept = Math.clamp((long) tick - this.firstTick, 0, this.frameCount);

        if (kept < this.frameCount) {
            this.dataLength = this.frameOffsets[kept];
            this.frameCount = kept;

            if (this.cursorFrame >= kept) {
                this.cursorFrame  = -1;
                this.cursorLength = 0;
            }

            if (kept == 0) {
                this.lastLength = 0;
            } else {
                this.decodeFrame(kept - 1);
                this.lastValues = ensureCapacity(this.lastValues, this.cursorLength, 0);
                System.arraycopy(this.cursorValues, 0, this.lastValues, 0, this.cursorLength);

                this.lastLength = this.cursorLength;
            }
        }
    }

    /**
     * Drops the frames of the confirmed ticks, the ticks below a count, and codes the oldest kept frame again against no frame.
     *
     * @param ticks the number of ticks confirmed so far
     */
    @ApiStatus.Internal
    public void confirm(int ticks) {
        int dropped = Math.clamp((long) ticks - this.firstTick, 0, this.frameCount);

        if (dropped == 0) {
            return;
        }

        if (dropped == this.frameCount) {
            this.dropFrames();
            this.firstTick = ticks;

            return;
        }

        this.decodeFrame(dropped);

        int restStart = dropped + 1 < this.frameCount ? this.frameOffsets[dropped + 1] : this.dataLength;
        int restLength = this.dataLength - restStart;
        int keyLength = encodedLength(this.cursorValues, this.cursorLength, this.cursorValues, 0);

        this.spareData = ensureCapacity(this.spareData, keyLength + restLength, 0);

        int keyEnd = encode(this.spareData, 0, this.cursorValues, this.cursorLength, this.cursorValues, 0);

        System.arraycopy(this.data, restStart, this.spareData, keyEnd, restLength);

        this.frameOffsets[0] = 0;

        for (int frame = 1; frame < this.frameCount - dropped; frame++) {
            this.frameOffsets[frame] = this.frameOffsets[frame + dropped] - restStart + keyEnd;
        }

        byte[] previousData = this.data;

        this.data        = this.spareData;
        this.spareData   = previousData;
        this.dataLength  = keyEnd + restLength;
        this.frameCount -= dropped;
        this.firstTick += dropped;
        this.cursorFrame = 0;
    }

    /**
     * Keeps the current values of every source as the live values for the next first run.
     */
    private void keepLiveValues() {
        this.captureValues();

        int length = this.writer.getLength();

        this.liveValues = ensureCapacity(this.liveValues, length, 0);
        System.arraycopy(this.writer.getBuffer(), 0, this.liveValues, 0, length);

        this.liveLength  = length;
        this.liveKept    = true;
        this.liveApplied = false;
    }

    /**
     * Captures the values of every source as the frame of a tick, coded against the last frame.
     */
    private void captureFrame(int tick) {
        this.captureValues();

        byte[] values = this.writer.getBuffer();
        int length = this.writer.getLength();

        if (this.frameCount == 0) {
            this.firstTick  = tick;
            this.lastLength = 0;
        }

        int frameLength = encodedLength(values, length, this.lastValues, this.lastLength);

        this.frameOffsets = ensureCapacity(this.frameOffsets, this.frameCount + 1);
        this.data         = ensureCapacity(this.data, this.dataLength + frameLength, this.dataLength);

        this.frameOffsets[this.frameCount] = this.dataLength;

        this.dataLength = encode(this.data, this.dataLength, values, length, this.lastValues, this.lastLength);
        this.frameCount++;

        this.lastValues = ensureCapacity(this.lastValues, length, 0);
        System.arraycopy(values, 0, this.lastValues, 0, length);

        this.lastLength = length;
    }

    /**
     * Writes the values of every source, in order, into the record's writer.
     */
    private void captureValues() {
        this.writer.reset(this.types);

        for (int index = 0; index < this.sources.size(); index++) {
            this.sources.get(index).writeMachineInputs(this.writer);
        }
    }

    /**
     * Lets every source read its values, in order, and checks that they read every value.
     */
    private void applyValues(byte @NotNull [] values, int length) {
        StateSnapshotReader valueReader = this.reader;

        valueReader.reset(values, 0, length);

        try {
            for (int index = 0; index < this.sources.size(); index++) {
                this.sources.get(index).readMachineInputs(valueReader);
            }

            if (!valueReader.isFinished()) {
                throw Exceptions.newIllegalStateException("The machine input sources leave values of their record unread.");
            }
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }

    /**
     * Decodes a frame into the cursor, forward from the frame the cursor holds, or from the oldest frame if the cursor holds a later one.
     */
    private void decodeFrame(int frame) {
        if (this.cursorFrame > frame) {
            this.cursorFrame  = -1;
            this.cursorLength = 0;
        }

        while (this.cursorFrame < frame) {
            this.cursorFrame++;
            this.decodeNext(this.frameOffsets[this.cursorFrame]);
        }
    }

    /**
     * Decodes the frame that starts at an offset of the data against the values of the cursor, in place.
     */
    private void decodeNext(int offset) {
        this.readOffset = offset;

        int length = this.readVarint();

        this.cursorValues = ensureCapacity(this.cursorValues, length, this.cursorLength);

        int index = 0;

        while (index < length) {
            index += this.readVarint();

            if (index >= length) {
                break;
            }

            int literal = this.readVarint();

            System.arraycopy(this.data, this.readOffset, this.cursorValues, index, literal);
            this.readOffset += literal;
            index += literal;
        }

        this.cursorLength = length;
    }

    /**
     * Reads one unsigned variable-length value of the data at the read offset and moves the offset past it.
     */
    private int readVarint() {
        int value = 0;
        int shift = 0;

        while (true) {
            byte read = this.data[this.readOffset++];

            value |= (read & 0x7F) << shift;

            if (read >= 0) {
                return value;
            }

            shift += 7;
        }
    }

    /**
     * Drops every frame and the cursor; the next frame is coded against no frame.
     */
    private void dropFrames() {
        this.dataLength   = 0;
        this.frameCount   = 0;
        this.lastLength   = 0;
        this.cursorFrame  = -1;
        this.cursorLength = 0;
    }
}
