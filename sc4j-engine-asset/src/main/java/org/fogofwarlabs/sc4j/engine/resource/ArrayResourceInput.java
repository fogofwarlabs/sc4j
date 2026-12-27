package org.fogofwarlabs.sc4j.engine.resource;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayInputStream;
import java.nio.channels.Channels;
import java.nio.channels.ReadableByteChannel;

/**
 * Reads one resource file from its contents in memory ({@link ResourceInput#of}).
 */
final class ArrayResourceInput implements ResourceInput {
    private final byte @NotNull [] contents;

    /**
     * Creates an {@link ArrayResourceInput} instance.
     *
     * @param contents the file contents, which the input keeps
     */
    ArrayResourceInput(byte @NotNull [] contents) {
        this.contents = contents;
    }

    /**
     * @return the size of the file in bytes
     */
    @Override
    public long getSize() {
        return this.contents.length;
    }


    /**
     * Opens a channel that reads the file from an offset to its end. The caller closes the channel.
     *
     * @param offset the offset of the first byte to read, from {@code 0} to {@link #getSize()}
     * @return the opened channel
     * @throws IllegalArgumentException if the offset is negative or past the end of the file
     */
    @Override
    public @NotNull ReadableByteChannel openChannel(long offset) {
        if (offset < 0 || offset > this.contents.length) {
            throw Exceptions.newIllegalArgumentException("The offset {0} is outside the file of {1} bytes.", offset, this.contents.length);
        }

        return Channels.newChannel(new ByteArrayInputStream(this.contents, (int) offset, this.contents.length - (int) offset));
    }

    /**
     * Reads the whole file. The caller does not change the returned array.
     *
     * @return the file contents, the array the input keeps
     */
    @Override
    public byte @NotNull [] readAllBytes() {
        return this.contents;
    }
}
