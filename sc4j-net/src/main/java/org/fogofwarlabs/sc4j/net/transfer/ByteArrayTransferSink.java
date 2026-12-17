package org.fogofwarlabs.sc4j.net.transfer;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * Takes the bytes of a payload in memory, up to a largest length, for example a map file a lobby receives.
 */
public final class ByteArrayTransferSink implements TransferSink {
    private static final int INITIAL_CAPACITY = 1 << 16;

    private final int maximumLength;

    private byte @NotNull [] bytes;
    private int length;

    /**
     * Creates an empty {@link ByteArrayTransferSink} instance.
     *
     * @param maximumLength the most bytes the sink takes
     */
    public ByteArrayTransferSink(int maximumLength) {
        this.maximumLength = maximumLength;

        this.bytes  = new byte[Math.min(INITIAL_CAPACITY, maximumLength)];
        this.length = 0;
    }

    /**
     * @return the number of bytes held, from the payload's start
     */
    @Override
    public long getLength() {
        return this.length;
    }

    /**
     * @return the most bytes the sink takes
     */
    @Override
    public long getMaximumLength() {
        return this.maximumLength;
    }

    /**
     * @return a copy of the bytes held
     */
    public byte @NotNull [] toByteArray() {
        return Arrays.copyOf(this.bytes, this.length);
    }


    /**
     * Reads held bytes into a buffer: as many as the buffer has room for, from its position to its limit.
     *
     * @param offset the offset of the first byte
     * @param target the buffer that receives the bytes
     * @throws IOException if the held bytes end before the buffer is full
     */
    @Override
    public void read(long offset, @NotNull ByteBuffer target) throws IOException {
        if (offset < 0L || offset + target.remaining() > this.length) {
            throw Exceptions.newIOException("The sink holds {0} bytes, not {1} bytes at {2}.", this.length, target.remaining(), offset);
        }

        target.put(this.bytes, (int) offset, target.remaining());
    }

    /**
     * Appends bytes after the held ones.
     *
     * @param data the bytes, read from their position to their limit
     * @throws IOException if the sink would hold more than its largest length
     */
    @Override
    public void write(@NotNull ByteBuffer data) throws IOException {
        int added = data.remaining();

        if (added > this.maximumLength - this.length) {
            throw Exceptions.newIOException("The sink takes at most {0} bytes.", this.maximumLength);
        }

        if (this.length + added > this.bytes.length) {
            this.bytes = Arrays.copyOf(this.bytes, (int) Math.min(this.maximumLength, Math.max((long) this.bytes.length * 2L, this.length + added)));
        }

        data.get(this.bytes, this.length, added);
        this.length += added;
    }

    /**
     * Drops every held byte.
     */
    @Override
    public void truncate() {
        this.length = 0;
    }
}
