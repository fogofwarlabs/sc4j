package org.fogofwarlabs.sc4j.net.transfer;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Gives the bytes of a payload held in memory, for example a map file a lobby offers.
 */
public final class ByteArrayTransferSource implements TransferSource {
    private final byte @NotNull [] payload;

    /**
     * Creates a {@link ByteArrayTransferSource} instance.
     *
     * @param payload the payload's bytes, not copied; the caller does not change them while they are offered
     */
    public ByteArrayTransferSource(byte @NotNull [] payload) {
        this.payload = payload;
    }

    /**
     * @return the payload's size in bytes
     */
    @Override
    public long getSize() {
        return this.payload.length;
    }


    /**
     * Reads payload bytes into a buffer: as many as the buffer has room for, from its position to its limit.
     *
     * @param offset the offset of the first byte in the payload
     * @param target the buffer that receives the bytes
     * @throws IOException if the payload ends before the buffer is full
     */
    @Override
    public void read(long offset, @NotNull ByteBuffer target) throws IOException {
        if (offset < 0L || offset + target.remaining() > this.payload.length) {
            throw Exceptions.newIOException("The payload of {0} bytes has no {1} bytes at {2}.", this.payload.length, target.remaining(), offset);
        }

        target.put(this.payload, (int) offset, target.remaining());
    }
}
