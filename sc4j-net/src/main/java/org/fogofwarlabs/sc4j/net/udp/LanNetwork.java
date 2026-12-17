package org.fogofwarlabs.sc4j.net.udp;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.net.*;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.net.InetSocketAddress;

/**
 * Connects the machines of a local network over one UDP socket: the engine's {@link GameNetwork} of a local network. The room discovery, the
 * lobby, the lockstep transport and the transfer of payloads share the socket by port ({@link DatagramPorts}); a machine's network address is
 * the address of its socket. A host binds the network's well-known port {@value #DEFAULT_PORT}, so that the guests' room queries find it; a
 * guest binds any free port. Every peer is reachable directly ({@link PeerReachability#direct()}).
 * <p>
 * The network is not thread-safe and owns its socket.
 */
public final class LanNetwork implements GameNetwork<InetSocketAddress> {
    /**
     * The engine's default UDP port of a local network: a host's port, where the room queries and the guests go.
     */
    public static final int DEFAULT_PORT = 6120;

    /**
     * Creates a {@link LanNetwork} instance on a new UDP socket.
     *
     * @param address the local address of the socket, for example {@code 127.0.0.1} with port {@code 0} for any free port
     * @return the created {@link LanNetwork} instance
     * @throws IOException if the address cannot be bound
     */
    public static @NotNull LanNetwork open(@NotNull InetSocketAddress address) throws IOException {
        UdpDatagramEndpoint endpoint = UdpDatagramEndpoint.open(address);

        try {
            return new LanNetwork(endpoint);
        } catch (IOException | RuntimeException exception) {
            IgnoreException.execute(
                    endpoint::close
            );

            throw exception;
        }
    }


    private final @NotNull InetSocketAddress localAddress;
    private final @NotNull DatagramPorts<InetSocketAddress> ports;

    /**
     * Creates a {@link LanNetwork} instance over an endpoint: a UDP endpoint, an in-memory endpoint of a test network or a wrapper of either.
     *
     * @param endpoint the endpoint, which the network owns and closes
     * @throws IOException if the endpoint is closed
     */
    public LanNetwork(@NotNull DatagramEndpoint endpoint) throws IOException {
        this(endpoint, endpoint.getLocalAddress());
    }

    /**
     * Creates a {@link LanNetwork} instance over a link of socket addresses, for example a {@link DelayedDatagramLink} around an endpoint.
     *
     * @param link         the link, which the network owns and closes
     * @param localAddress the address the link receives at
     */
    public LanNetwork(@NotNull DatagramLink<InetSocketAddress> link, @NotNull InetSocketAddress localAddress) {
        this.localAddress = localAddress;
        this.ports        = new DatagramPorts<>(link);
    }

    /**
     * @return this machine's address on the network: the address of its socket
     */
    @Override
    public @NotNull InetSocketAddress getLocalAddress() {
        return this.localAddress;
    }

    /**
     * @return the wire form of socket addresses
     */
    @Override
    public @NotNull AddressCodec<InetSocketAddress> getAddressCodec() {
        return SocketAddressCodec.INSTANCE;
    }

    /**
     * @return the reachability of plain sockets: every peer is reachable directly
     */
    @Override
    public @NotNull PeerReachability<InetSocketAddress> getReachability() {
        return PeerReachability.direct();
    }

    /**
     * Returns the longest datagram a port of the network carries. The length is known from the network's creation, before any port is opened,
     * so a protocol may size its messages first; every port reports the same ({@link DatagramLink#getMaximumDatagramLength()}). A game port
     * that carries the room key tag carries {@value AuthenticatedDatagramLink#TAG_LENGTH} bytes less.
     *
     * @return the longest datagram a port carries, in bytes: the socket's less the port number
     */
    @Override
    public int getMaximumDatagramLength() {
        return this.ports.getMaximumDatagramLength();
    }

    /**
     * @return {@code false}: any machine that reaches the socket can send a datagram to a port
     */
    @Override
    public boolean isAuthenticated() {
        return false;
    }


    /**
     * Opens a port of the network: the returned link sends and receives the datagrams of the port. Closing the link closes the port.
     *
     * @param port the port number, {@code 0} to {@value DatagramPorts#MAXIMUM_PORT}
     * @return the port's link
     * @throws IllegalArgumentException if the port number is out of range
     * @throws IllegalStateException    if the port is open already or the network is closed
     */
    @Override
    public @NotNull DatagramLink<InetSocketAddress> openPort(int port) {
        return this.ports.open(port);
    }

    /**
     * Carries out the network's own work: a socket has none.
     */
    @Override
    public void poll() {
    }


    /**
     * Closes the network: its ports and its socket. A socket that cannot be closed is logged and ignored; calling it again does nothing.
     */
    @Override
    public void close() {
        IgnoreException.execute(
                this.ports::close
        );
    }
}
