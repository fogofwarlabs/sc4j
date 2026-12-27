package org.fogofwarlabs.sc4j.engine.resource.texel;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.resource.ResourceFiles;
import org.fogofwarlabs.sc4j.engine.resource.ResourceInput;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import java.nio.channels.ReadableByteChannel;

/**
 * Reads a range of a resource file at each read ({@link ByteContent#ofResource}). The reads of one context share the opened file
 * ({@link ContentReadContext#openShared}).
 */
final class ResourceByteContent implements ByteContent {
    /**
     * The most bytes read into one buffer view of the destination.
     */
    private static final int MAXIMUM_CHUNK_SIZE = 1 << 30;

    private final @NotNull ResourceFiles files;
    private final @NotNull String path;

    private final long offset;
    private final long size;

    /**
     * Creates a {@link ResourceByteContent} instance.
     *
     * @param files  the files that hold the file
     * @param path   the path of the file
     * @param offset the offset of the first byte in the file
     * @param size   the number of bytes
     * @throws IllegalArgumentException if the offset or the size is negative
     */
    ResourceByteContent(@NotNull ResourceFiles files, @NotNull String path, long offset, long size) {
        if (offset < 0 || size < 0) {
            throw Exceptions.newIllegalArgumentException("A file range needs a positive offset and size: {0}, {1}", offset, size);
        }

        this.files = files;
        this.path  = path;

        this.offset = offset;
        this.size   = size;
    }

    /**
     * @return the number of bytes
     */
    @Override
    public long getByteSize() {
        return this.size;
    }

    /**
     * Finds the resident bytes, which a reader takes without a copy.
     *
     * @return {@code null}, the bytes are read from the file at each read
     */
    @Override
    public @Nullable MemorySegment findSegment() {
        return null;
    }


    /**
     * Reads the bytes into a segment: exactly {@link #getByteSize()} bytes from the start of the segment. Safe on several threads at once.
     *
     * @param context     the context of the read, which shares the files that several contents read
     * @param destination receives the bytes from its start
     * @throws IllegalArgumentException if the segment is smaller than the bytes
     * @throws IOException              if the file cannot be opened or read, or ends before the range does
     */
    @Override
    public void readInto(@NotNull ContentReadContext context, @NotNull MemorySegment destination) throws IOException {
        if (destination.byteSize() < this.size) {
            throw Exceptions.newIllegalArgumentException("{0} bytes do not fit {1}.", this.size, destination.byteSize());
        }

        ResourceInput input = context.openShared(this.files, this.path);

        if (this.offset + this.size > input.getSize()) {
            throw Exceptions.newIOException("{0}!{1}: the range of {2} bytes at {3} leaves the file of {4} bytes.",
                                            this.files.getLocation(), this.path, this.size, this.offset, input.getSize());
        }

        try (ReadableByteChannel channel = input.openChannel(this.offset)) {
            for (long position = 0; position < this.size; ) {
                int length = (int) Math.min(MAXIMUM_CHUNK_SIZE, this.size - position);
                ByteBuffer buffer = destination.asSlice(position, length).asByteBuffer();

                while (buffer.hasRemaining()) {
                    if (channel.read(buffer) < 0) {
                        throw Exceptions.newIOException("{0}!{1}: the file ends inside the range of {2} bytes at {3}.",
                                                        this.files.getLocation(), this.path, this.size, this.offset);
                    }
                }

                position += length;
            }
        }
    }
}
