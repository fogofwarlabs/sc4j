package org.fogofwarlabs.sc4j.engine.resource.texel;

import org.fogofwarlabs.sc4j.engine.resource.ResourceFiles;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.lang.foreign.MemorySegment;

/**
 * Holds the bytes of one level of a layer: resident bytes that a reader takes without a copy ({@link #findSegment}), or bytes that are read
 * from their file each time ({@link #readInto}). The bytes never change; every read gives the same bytes.
 * <p>
 * {@link #readInto} may run on several threads at once and any number of times, for example to read a level again after its texture was
 * released. Contents of one file share the file through {@link ContentReadContext#openShared}, so a read of several layers of one file reads
 * the file once per context. A mod implements its own contents for a storage of its own.
 */
public interface ByteContent {
    /**
     * Creates a {@link ByteContent} instance of resident bytes.
     *
     * @param bytes the bytes, copied
     * @return the created {@link ByteContent} instance
     */
    static @NotNull ByteContent copyOf(byte @NotNull [] bytes) {
        return new SegmentByteContent(MemorySegment.ofArray(bytes.clone()).asReadOnly());
    }

    /**
     * Creates a {@link ByteContent} instance over resident bytes without a copy. The caller does not change the bytes and keeps the memory of
     * a native segment alive while the content is used.
     *
     * @param segment the bytes
     * @return the created {@link ByteContent} instance, which reads a read-only view of the segment
     */
    static @NotNull ByteContent wrap(@NotNull MemorySegment segment) {
        return new SegmentByteContent(segment.asReadOnly());
    }

    /**
     * Creates a {@link ByteContent} instance of a range of a resource file, read from the file at each read ({@link ResourceFiles#open}). The
     * reads of one context open the file once ({@link ContentReadContext#openShared}).
     *
     * @param files  the files that hold the file, open while the content is read
     * @param path   the path of the file
     * @param offset the offset of the first byte in the file
     * @param size   the number of bytes
     * @return the created {@link ByteContent} instance
     * @throws IllegalArgumentException if the offset or the size is negative
     */
    static @NotNull ByteContent ofResource(@NotNull ResourceFiles files, @NotNull String path, long offset, long size) {
        return new ResourceByteContent(files, path, offset, size);
    }


    /**
     * @return the number of bytes
     */
    long getByteSize();

    /**
     * Finds the resident bytes, which a reader takes without a copy.
     *
     * @return a read-only segment of exactly {@link #getByteSize()} bytes, or {@code null} if the bytes are read from a file at each read
     */
    @Nullable MemorySegment findSegment();


    /**
     * Reads the bytes into a segment: exactly {@link #getByteSize()} bytes from the start of the segment. Safe on several threads at once.
     *
     * @param context     the context of the read, which shares the files that several contents read
     * @param destination receives the bytes from its start
     * @throws IllegalArgumentException if the segment is smaller than the bytes
     * @throws IOException              if the bytes cannot be read
     */
    void readInto(@NotNull ContentReadContext context, @NotNull MemorySegment destination) throws IOException;
}
