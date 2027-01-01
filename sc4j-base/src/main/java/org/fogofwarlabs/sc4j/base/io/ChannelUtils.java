package org.fogofwarlabs.sc4j.base.io;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;

/**
 * Reads whole blocks from channels.
 */
public final class ChannelUtils {
    /**
     * Fills a buffer from a position of a channel. Threads that read one channel only through this method do not disturb each other; the channel's
     * own position is moved.
     *
     * @param channel  the channel
     * @param position the position of the first byte
     * @param target   the buffer, filled from its position to its limit
     * @throws EOFException if the channel ends before the buffer is full
     * @throws IOException  if the channel cannot be read
     */
    public static void readFully(@NotNull SeekableByteChannel channel, long position, @NotNull ByteBuffer target) throws IOException {
        // Moving and reading are two steps of the channel.
        synchronized (channel) {
            channel.position(position);

            while (target.hasRemaining()) {
                if (channel.read(target) < 0) {
                    throw new EOFException(Exceptions.format("The channel ends {0} bytes too early.", target.remaining()));
                }
            }
        }
    }


    private ChannelUtils() {
    }
}
