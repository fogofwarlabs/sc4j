package org.fogofwarlabs.sc4j.net.transfer;

import org.jetbrains.annotations.NotNull;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Gives the bytes of a payload a peer offers ({@link TransferService#offer}): the sending side reads each chunk when it sends it, so a payload
 * is never held in memory as a whole. Its owner closes it once nothing reads it any more.
 */
public interface TransferSource extends Closeable {
    /**
     * @return the payload's size in bytes
     */
    long getSize();


    /**
     * Reads payload bytes into a buffer: as many as the buffer has room for, from its position to its limit.
     *
     * @param offset the offset of the first byte in the payload
     * @param target the buffer that receives the bytes
     * @throws IOException if the bytes cannot be read or the payload ends before the buffer is full
     */
    void read(long offset, @NotNull ByteBuffer target) throws IOException;

    /**
     * Releases what the source holds; by default nothing.
     *
     * @throws IOException if the source cannot be released
     */
    @Override
    default void close() throws IOException {
    }
}
