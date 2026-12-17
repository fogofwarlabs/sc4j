package org.fogofwarlabs.sc4j.net;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Sends and receives datagrams between this machine and the other participants of a network without blocking, each datagram addressed by the
 * network's own address type: the socket address of a UDP endpoint, or a participant of an overlay network. A port of a {@link DatagramPorts}
 * multiplexer is a link too. Datagrams may be lost, duplicated or reordered; the protocols above handle it. A datagram is at most
 * {@link #getMaximumDatagramLength()} bytes.
 *
 * @param <A> the type of the addresses
 */
public interface DatagramLink<A> extends Closeable {
    /**
     * @return the longest datagram the link carries, in bytes
     */
    int getMaximumDatagramLength();


    /**
     * Sends one datagram: the remaining bytes of the buffer.
     *
     * @param datagram the datagram, read from its position to its limit, at most {@link #getMaximumDatagramLength()} bytes
     * @param target   the receiver's address
     * @throws IOException if the link is closed or the datagram cannot be sent
     */
    void send(@NotNull ByteBuffer datagram, @NotNull A target) throws IOException;

    /**
     * Receives the next waiting datagram into the buffer, from its position; a datagram longer than the remaining space is cut. Returns at once
     * when none is waiting.
     *
     * @param buffer the buffer that receives the datagram
     * @return the sender's address, or {@code null} if no datagram is waiting
     * @throws IOException if the link is closed
     */
    @Nullable A receive(@NotNull ByteBuffer buffer) throws IOException;


    /**
     * Closes the link; it receives and sends nothing afterwards.
     *
     * @throws IOException if the link cannot be closed
     */
    @Override
    void close() throws IOException;
}
