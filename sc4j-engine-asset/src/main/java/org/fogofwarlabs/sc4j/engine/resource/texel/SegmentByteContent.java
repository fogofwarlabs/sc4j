package org.fogofwarlabs.sc4j.engine.resource.texel;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.MemorySegment;

/**
 * Holds resident bytes in a read-only segment ({@link ByteContent#copyOf}, {@link ByteContent#wrap}).
 */
final class SegmentByteContent implements ByteContent {
    private final @NotNull MemorySegment segment;

    /**
     * Creates a {@link SegmentByteContent} instance.
     *
     * @param segment the bytes, read-only
     */
    SegmentByteContent(@NotNull MemorySegment segment) {
        this.segment = segment;
    }

    /**
     * @return the number of bytes
     */
    @Override
    public long getByteSize() {
        return this.segment.byteSize();
    }

    /**
     * Finds the resident bytes, which a reader takes without a copy.
     *
     * @return a read-only segment of exactly {@link #getByteSize()} bytes
     */
    @Override
    public @NotNull MemorySegment findSegment() {
        return this.segment;
    }


    /**
     * Reads the bytes into a segment: exactly {@link #getByteSize()} bytes from the start of the segment. Safe on several threads at once.
     *
     * @param context     the context of the read, which shares the files that several contents read
     * @param destination receives the bytes from its start
     * @throws IllegalArgumentException if the segment is smaller than the bytes
     */
    @Override
    public void readInto(@NotNull ContentReadContext context, @NotNull MemorySegment destination) {
        if (destination.byteSize() < this.segment.byteSize()) {
            throw Exceptions.newIllegalArgumentException("{0} bytes do not fit {1}.", this.segment.byteSize(), destination.byteSize());
        }

        MemorySegment.copy(this.segment, 0, destination, 0, this.segment.byteSize());
    }
}
