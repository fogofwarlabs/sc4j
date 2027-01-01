package org.fogofwarlabs.sc4j.net.udp;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.net.*;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Connects the machines of a local network over one UDP socket: the engine's {@link GameNetwork} of a local network. The room discovery, the
 * lobby, the lockstep transport and the transfer of payloads share the socket by port ({@link DatagramPorts}); a machine's network address is
 * the address of its socket. A host binds the network's well-known port {@value #DEFAULT_PORT}, so that the guests' room queries find it; a
 * guest binds any free port. Every peer is reachable directly ({@link PeerReachability#direct()}).
 * <p>
 * Every datagram starts with the engine's mark, and a received datagram without it is dropped: the network talks only with local networks of the
 * engine, so a mod needs no permission for it.
 * <p>
 * The network is not thread-safe and owns its socket.
 */
public final class LanNetwork implements GameNetwork<NetworkAddress> {
    /**
     * The engine's default UDP port of a local network: a host's port, where the room queries and the guests go.
     */
    public static final int DEFAULT_PORT = 6120;

    /**
     * The longest datagram of a socket the network opens: the usual length and the mark.
     */
    private static final int MAXIMUM_DATAGRAM_LENGTH = UdpDatagramEndpoint.DEFAULT_MAXIMUM_DATAGRAM_LENGTH + MarkedDatagramLink.MARK_LENGTH;

    /**
     * Creates a {@link LanNetwork} instance on a new UDP socket.
     *
     * @param address the local address of the socket, for example {@code 127.0.0.1} with port {@code 0} for any free port
     * @return the created {@link LanNetwork} instance
     * @throws IOException if the address cannot be bound
     */
    @OpenToMods("Sends only marked packets of the LAN rooms.")
    public static @NotNull LanNetwork open(@NotNull NetworkAddress address) throws IOException {
        EndpointSettings settings = new EndpointSettings.Builder(address).setMaximumDatagramLength(MAXIMUM_DATAGRAM_LENGTH).build();
        UdpDatagramEndpoint endpoint = UdpDatagramEndpoint.open(settings);

        try {
            return new LanNetwork(endpoint);
        } catch (IOException | RuntimeException exception) {
            IgnoreException.execute(
                    endpoint::close
            );

            throw exception;
        }
    }


    private final @NotNull NetworkAddress localAddress;
    private final @NotNull DatagramPorts<NetworkAddress> ports;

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
     * Creates a {@link LanNetwork} instance over a link of network addresses, for example a {@link DelayedDatagramLink} around an endpoint.
     *
     * @param link         the link, which the network owns and closes
     * @param localAddress the address the link receives at
     */
    public LanNetwork(@NotNull DatagramLink<NetworkAddress> link, @NotNull NetworkAddress localAddress) {
        this.localAddress = localAddress;
        this.ports        = new DatagramPorts<>(new MarkedDatagramLink<>(link));
    }

    /**
     * @return this machine's address on the network: the address of its socket
     */
    @Override
    public @NotNull NetworkAddress getLocalAddress() {
        return this.localAddress;
    }

    /**
     * @return the wire form of network addresses
     */
    @Override
    public @NotNull AddressCodec<NetworkAddress> getAddressCodec() {
        return NetworkAddressCodec.INSTANCE;
    }

    /**
     * @return the reachability of plain sockets: every peer is reachable directly
     */
    @Override
    public @NotNull PeerReachability<NetworkAddress> getReachability() {
        return PeerReachability.direct();
    }

    /**
     * Returns the longest datagram a port of the network carries. The length is known from the network's creation, before any port is opened,
     * so a protocol may size its messages first; every port reports the same ({@link DatagramLink#getMaximumDatagramLength()}). A game port
     * that carries the room key tag carries {@value AuthenticatedDatagramLink#TAG_LENGTH} bytes less.
     *
     * @return the longest datagram a port carries, in bytes: the socket's less the mark and the port number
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
    public @NotNull DatagramLink<NetworkAddress> openPort(int port) {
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
