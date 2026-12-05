package org.fogofwarlabs.sc4j.net.reliable;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Frames messages on a {@link ReliableStream}: each message is its length ({@value #LENGTH_BYTES} bytes, big-endian) and its bytes. A framing
 * keeps the part of a message read so far, so one framing belongs to one stream's reading side.
 */
public final class MessageFraming {
    /**
     * The bytes of a message's length.
     */
    public static final int LENGTH_BYTES = Integer.BYTES;

    private final int maximumMessageLength;

    private final @NotNull ByteBuffer header;
    private @Nullable ByteBuffer body;

    /**
     * Creates a {@link MessageFraming} instance before the first message.
     *
     * @param maximumMessageLength the longest message written or read
     * @throws IllegalArgumentException if the length is negative
     */
    public MessageFraming(int maximumMessageLength) {
        if (maximumMessageLength < 0) {
            throw Exceptions.newIllegalArgumentException("Invalid message length: {0}", maximumMessageLength);
        }

        this.maximumMessageLength = maximumMessageLength;

        this.header = ByteBuffer.allocate(LENGTH_BYTES);
        this.body   = null;
    }

    /**
     * @return the longest message written or read
     */
    public int getMaximumMessageLength() {
        return this.maximumMessageLength;
    }


    /**
     * Writes a message to a stream: its length and its bytes.
     *
     * @param stream  the stream
     * @param message the message bytes
     * @throws IllegalArgumentException if the message is longer than the maximum
     */
    public void write(@NotNull ReliableStream<?> stream, byte @NotNull [] message) {
        if (message.length > this.maximumMessageLength) {
            throw Exceptions.newIllegalArgumentException("A message has at most {0} bytes, not {1}.", this.maximumMessageLength, message.length);
        }

        stream.write(ByteBuffer.allocate(LENGTH_BYTES + message.length).putInt(message.length).put(message).array());
    }

    /**
     * Reads the next complete message from a stream.
     *
     * @param stream the stream
     * @return the message bytes, or {@code null} while the stream holds no complete message
     * @throws IOException if a message is longer than the maximum
     */
    public byte @Nullable [] read(@NotNull ReliableStream<?> stream) throws IOException {
        ByteBuffer complete = this.body;

        if (complete == null) {
            stream.read(this.header);

            if (this.header.hasRemaining()) {
                return null;
            }

            int length = this.header.flip().getInt();

            this.header.clear();

            if (length < 0 || length > this.maximumMessageLength) {
                throw Exceptions.newIOException("Invalid message length: {0}", length);
            }

            complete = ByteBuffer.allocate(length);

            this.body = complete;
        }

        stream.read(complete);

        if (complete.hasRemaining()) {
            return null;
        }

        this.body = null;

        return complete.array();
    }
}
