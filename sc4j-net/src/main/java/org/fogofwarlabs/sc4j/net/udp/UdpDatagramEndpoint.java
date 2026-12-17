package org.fogofwarlabs.sc4j.net.udp;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.channels.DatagramChannel;

/**
 * Sends and receives UDP datagrams at one local IPv4 address: the engine network's default {@link DatagramEndpoint}, a non-blocking
 * {@link DatagramChannel}. A port unreachable notice of an earlier send (a participant that closed its endpoint) is not an error of the
 * receive. The endpoint asks the system for send and receive buffers of {@value #SOCKET_BUFFER_SIZE} bytes to keep the datagrams
 * arriving between two receives of its owner's loop; the system may give less. It may send to a broadcast address (a room query on a local
 * network). A datagram is at most the endpoint's maximum length, by default {@value #DEFAULT_MAXIMUM_DATAGRAM_LENGTH} bytes, below the usual
 * path MTU.
 */
public final class UdpDatagramEndpoint implements DatagramEndpoint {
    /**
     * The size of the send and receive buffers the endpoint asks the system for, in bytes.
     */
    public static final int SOCKET_BUFFER_SIZE = 4 * 1024 * 1024;

    /**
     * The longest datagram an endpoint carries by default, below the usual path MTU.
     */
    public static final int DEFAULT_MAXIMUM_DATAGRAM_LENGTH = 1200;
    /**
     * The longest datagram UDP over IPv4 carries.
     */
    public static final int LARGEST_DATAGRAM_LENGTH = 65507;

    /**
     * Creates a {@link UdpDatagramEndpoint} instance bound to a local address, carrying datagrams of at most
     * {@value #DEFAULT_MAXIMUM_DATAGRAM_LENGTH} bytes.
     *
     * @param address the local address, for example {@code 127.0.0.1} with port {@code 0} for any free port
     * @return the created {@link UdpDatagramEndpoint} instance
     * @throws IOException if the address cannot be bound
     */
    public static @NotNull UdpDatagramEndpoint open(@NotNull InetSocketAddress address) throws IOException {
        return open(address, DEFAULT_MAXIMUM_DATAGRAM_LENGTH);
    }

    /**
     * Creates a {@link UdpDatagramEndpoint} instance bound to a local address.
     *
     * @param address               the local address, for example {@code 127.0.0.1} with port {@code 0} for any free port
     * @param maximumDatagramLength the longest datagram the endpoint carries, {@code 1} to {@value #LARGEST_DATAGRAM_LENGTH}
     * @return the created {@link UdpDatagramEndpoint} instance
     * @throws IOException              if the address cannot be bound
     * @throws IllegalArgumentException if the maximum length is out of range
     */
    public static @NotNull UdpDatagramEndpoint open(@NotNull InetSocketAddress address, int maximumDatagramLength) throws IOException {
        if (maximumDatagramLength < 1 || maximumDatagramLength > LARGEST_DATAGRAM_LENGTH) {
            throw Exceptions.newIllegalArgumentException("Invalid UDP datagram length: {0}", maximumDatagramLength);
        }

        DatagramChannel channel = DatagramChannel.open(StandardProtocolFamily.INET);

        try {
            channel.configureBlocking(false);
            channel.setOption(StandardSocketOptions.SO_RCVBUF, SOCKET_BUFFER_SIZE);
            channel.setOption(StandardSocketOptions.SO_SNDBUF, SOCKET_BUFFER_SIZE);
            channel.setOption(StandardSocketOptions.SO_BROADCAST, true);
            channel.bind(address);
        } catch (IOException exception) {
            channel.close();

            throw exception;
        }

        return new UdpDatagramEndpoint(channel, maximumDatagramLength);
    }


    private final @NotNull DatagramChannel channel;
    private final int maximumDatagramLength;

    private UdpDatagramEndpoint(@NotNull DatagramChannel channel, int maximumDatagramLength) {
        this.channel               = channel;
        this.maximumDatagramLength = maximumDatagramLength;
    }

    /**
     * @return the local address the endpoint receives at
     * @throws IOException if the endpoint is closed
     */
    @Override
    public @NotNull InetSocketAddress getLocalAddress() throws IOException {
        SocketAddress address = this.channel.getLocalAddress();

        if (!(address instanceof InetSocketAddress local)) {
            throw Exceptions.newIOException("The UDP endpoint is closed.");
        }

        return local;
    }

    /**
     * @return the longest datagram the link carries, in bytes
     */
    @Override
    public int getMaximumDatagramLength() {
        return this.maximumDatagramLength;
    }


    /**
     * Sends one datagram: the remaining bytes of the buffer.
     *
     * @param datagram the datagram, read from its position to its limit, at most {@link #getMaximumDatagramLength()} bytes
     * @param target   the receiver's address
     * @throws IOException if the endpoint is closed, the datagram is longer than the maximum or cannot be sent
     */
    @Override
    public void send(@NotNull ByteBuffer datagram, @NotNull InetSocketAddress target) throws IOException {
        if (datagram.remaining() > this.maximumDatagramLength) {
            throw Exceptions.newIOException("A datagram of the endpoint has at most {0} bytes, not {1}.",
                                            this.maximumDatagramLength, datagram.remaining());
        }

        this.channel.send(datagram, target);
    }

    /**
     * Receives the next waiting datagram into the buffer, from its position; a datagram longer than the remaining space is cut. Returns at once
     * when none is waiting.
     *
     * @param buffer the buffer that receives the datagram
     * @return the sender's address, or {@code null} if no datagram is waiting
     * @throws IOException if the endpoint is closed
     */
    @Override
    public @Nullable InetSocketAddress receive(@NotNull ByteBuffer buffer) throws IOException {
        while (true) {
            SocketAddress source;

            try {
                source = this.channel.receive(buffer);
            } catch (PortUnreachableException exception) {
                continue;
            }

            return (InetSocketAddress) source;
        }
    }


    /**
     * Closes the endpoint; it receives and sends nothing afterwards.
     *
     * @throws IOException if the endpoint cannot be closed
     */
    @Override
    public void close() throws IOException {
        this.channel.close();
    }
}
