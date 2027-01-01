package org.fogofwarlabs.sc4j.net.udp;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.net.LocalInterface;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Sends and receives UDP datagrams at one local IPv4 address: the engine network's default {@link DatagramEndpoint}, a non-blocking
 * {@link DatagramChannel}. A port unreachable notice of an earlier send (a participant that closed its endpoint) is not an error of the
 * receive. The endpoint asks the system for send and receive buffers of {@value #SOCKET_BUFFER_SIZE} bytes to keep the datagrams
 * arriving between two receives of its owner's loop; the system may give less. It may send to a broadcast address (a room query on a local
 * network) and join multicast groups ({@link #join}). A datagram is at most the endpoint's maximum length, by default
 * {@value #DEFAULT_MAXIMUM_DATAGRAM_LENGTH} bytes, below the usual path MTU.
 * <p>
 * One thread may receive and wait ({@link #waitForDatagram}) while others send. {@link #close()} ends a wait.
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
     * Creates a {@link UdpDatagramEndpoint} instance bound to the local address of its settings.
     *
     * @param settings the local address and the options of the endpoint
     * @return the created {@link UdpDatagramEndpoint} instance
     * @throws IOException              if the address cannot be bound
     * @throws IllegalArgumentException if the address is no IPv4 address
     */
    @ClosedToMods("Use NetworkAccess.openEndpoint.")
    public static @NotNull UdpDatagramEndpoint open(@NotNull EndpointSettings settings) throws IOException {
        DatagramChannel channel = DatagramChannel.open(StandardProtocolFamily.INET);

        try {
            channel.configureBlocking(false);
            channel.setOption(StandardSocketOptions.SO_RCVBUF, SOCKET_BUFFER_SIZE);
            channel.setOption(StandardSocketOptions.SO_SNDBUF, SOCKET_BUFFER_SIZE);
            channel.setOption(StandardSocketOptions.SO_BROADCAST, true);
            channel.setOption(StandardSocketOptions.IP_MULTICAST_TTL, settings.getMulticastHops());
            channel.setOption(StandardSocketOptions.IP_MULTICAST_LOOP, settings.isMulticastLoopback());

            if (settings.isPortShared()) {
                channel.setOption(StandardSocketOptions.SO_REUSEADDR, true);
            }

            channel.bind(settings.getAddress().toSocketAddress());
        } catch (IOException | RuntimeException exception) {
            channel.close();

            throw exception;
        }

        return new UdpDatagramEndpoint(channel, settings.getMaximumDatagramLength());
    }


    private final @NotNull DatagramChannel channel;
    private final int maximumDatagramLength;

    private final @NotNull Object lock;
    private final @NotNull List<@NotNull MembershipKey> memberships;
    private @Nullable Selector selector;

    private UdpDatagramEndpoint(@NotNull DatagramChannel channel, int maximumDatagramLength) {
        this.channel               = channel;
        this.maximumDatagramLength = maximumDatagramLength;

        this.lock        = new Object();
        this.memberships = new ArrayList<>();
        this.selector    = null;
    }

    /**
     * @return the local address the endpoint receives at
     * @throws IOException if the endpoint is closed
     */
    @OpenToMods("Only NetworkAccess.openEndpoint gives a mod an endpoint.")
    @Override
    public @NotNull NetworkAddress getLocalAddress() throws IOException {
        SocketAddress address = this.channel.getLocalAddress();

        if (!(address instanceof InetSocketAddress local)) {
            throw Exceptions.newIOException("The UDP endpoint is closed.");
        }

        return NetworkAddress.of(local);
    }

    /**
     * @return the longest datagram the link carries, in bytes
     */
    @Override
    public int getMaximumDatagramLength() {
        return this.maximumDatagramLength;
    }


    /**
     * Receives the datagrams of a multicast group on an interface until the endpoint leaves it ({@link #leave}) or closes. Joining twice
     * changes nothing.
     *
     * @param group          the address of the group; its port is not used
     * @param localInterface the interface
     * @throws IOException              if the endpoint is closed or the interface cannot join
     * @throws IllegalArgumentException if the address is no IPv4 multicast address
     */
    @OpenToMods("Only NetworkAccess.openEndpoint gives a mod an endpoint.")
    public void join(@NotNull NetworkAddress group, @NotNull LocalInterface localInterface) throws IOException {
        synchronized (this.lock) {
            MembershipKey membership = this.channel.join(group.toSocketAddress().getAddress(), localInterface.toNetworkInterface());

            if (!this.memberships.contains(membership)) {
                this.memberships.add(membership);
            }
        }
    }

    /**
     * Stops receiving the datagrams of a multicast group on an interface. A group the endpoint did not join changes nothing.
     *
     * @param group          the address of the group; its port is not used
     * @param localInterface the interface
     */
    @OpenToMods("Only NetworkAccess.openEndpoint gives a mod an endpoint.")
    public void leave(@NotNull NetworkAddress group, @NotNull LocalInterface localInterface) {
        InetAddress address = group.toSocketAddress().getAddress();

        synchronized (this.lock) {
            for (MembershipKey membership : List.copyOf(this.memberships)) {
                if (membership.group().equals(address) && membership.networkInterface().equals(localInterface.toNetworkInterface())) {
                    membership.drop();
                    this.memberships.remove(membership);
                }
            }
        }
    }

    /**
     * Sends one datagram: the remaining bytes of the buffer.
     *
     * @param datagram the datagram, read from its position to its limit, at most {@link #getMaximumDatagramLength()} bytes
     * @param target   the receiver's IPv4 address
     * @throws IOException if the endpoint is closed, the datagram is longer than the maximum or cannot be sent, or the target is an IPv6 address
     */
    @OpenToMods("Only NetworkAccess.openEndpoint gives a mod an endpoint.")
    @Override
    public void send(@NotNull ByteBuffer datagram, @NotNull NetworkAddress target) throws IOException {
        if (datagram.remaining() > this.maximumDatagramLength) {
            throw Exceptions.newIOException("A datagram of the endpoint has at most {0} bytes, not {1}.",
                                            this.maximumDatagramLength, datagram.remaining());
        }

        InetSocketAddress address = target.toSocketAddress();

        if (!(address.getAddress() instanceof Inet4Address)) {
            throw Exceptions.newIOException("The endpoint sends to IPv4 addresses only, not to {0}.", target);
        }

        this.channel.send(datagram, address);
    }

    /**
     * Sends one datagram to a multicast group from an interface. Later datagrams to a group without an interface leave from the same one.
     *
     * @param datagram       the datagram, read from its position to its limit, at most {@link #getMaximumDatagramLength()} bytes
     * @param group          the group and its port
     * @param localInterface the interface the datagram leaves from
     * @throws IOException if the endpoint is closed, the datagram is longer than the maximum or cannot be sent
     */
    @OpenToMods("Only NetworkAccess.openEndpoint gives a mod an endpoint.")
    public void send(@NotNull ByteBuffer datagram, @NotNull NetworkAddress group, @NotNull LocalInterface localInterface) throws IOException {
        // Sets the socket's multicast interface and sends without another send between them.
        synchronized (this.lock) {
            this.channel.setOption(StandardSocketOptions.IP_MULTICAST_IF, localInterface.toNetworkInterface());
            this.send(datagram, group);
        }
    }

    /**
     * Receives the next waiting datagram into the buffer, from its position; a datagram longer than the remaining space is cut. Returns at once
     * when none is waiting.
     *
     * @param buffer the buffer that receives the datagram
     * @return the sender's address, or {@code null} if no datagram is waiting
     * @throws IOException if the endpoint is closed
     */
    @OpenToMods("Only NetworkAccess.openEndpoint gives a mod an endpoint.")
    @Override
    public @Nullable NetworkAddress receive(@NotNull ByteBuffer buffer) throws IOException {
        while (true) {
            SocketAddress source;

            try {
                source = this.channel.receive(buffer);
            } catch (PortUnreachableException exception) {
                continue;
            }

            return source instanceof InetSocketAddress address ? NetworkAddress.of(address) : null;
        }
    }

    /**
     * Waits until a datagram can be received, for an owner that receives on a thread of its own. An interrupt of the thread ends the wait.
     *
     * @param timeout the longest wait; zero or less only looks
     * @return {@code true} if a datagram may be waiting, {@code false} if the wait ended without one
     * @throws IOException if the endpoint is closed, also during the wait
     */
    @OpenToMods("Only NetworkAccess.openEndpoint gives a mod an endpoint.")
    public boolean waitForDatagram(@NotNull Duration timeout) throws IOException {
        Selector current;

        synchronized (this.lock) {
            if (!this.channel.isOpen()) {
                throw Exceptions.newIOException("The UDP endpoint is closed.");
            }

            if (this.selector == null) {
                this.selector = Selector.open();
                this.channel.register(this.selector, SelectionKey.OP_READ);
            }

            current = this.selector;
        }

        try {
            int ready = timeout.isPositive() ? current.select(Math.max(1L, timeout.toMillis())) : current.selectNow();

            current.selectedKeys().clear();

            return ready > 0;
        } catch (ClosedSelectorException exception) {
            throw Exceptions.newIOException(exception, "The UDP endpoint is closed.");
        }
    }


    /**
     * Closes the endpoint; it receives and sends nothing afterwards.
     *
     * @throws IOException if the endpoint cannot be closed
     */
    @OpenToMods("Only NetworkAccess.openEndpoint gives a mod an endpoint.")
    @Override
    public void close() throws IOException {
        synchronized (this.lock) {
            Selector current = this.selector;

            try {
                this.channel.close();
            } finally {
                // Frees the socket, which a registered channel keeps until its selector lets it go.
                if (current != null) {
                    IgnoreException.execute(
                            current::close
                    );
                }
            }
        }
    }
}
