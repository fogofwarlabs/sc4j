package org.fogofwarlabs.sc4j.net;

import org.jetbrains.annotations.NotNull;

import java.io.Closeable;
import java.io.IOException;

/**
 * Connects this machine with the other machines of a game: one datagram link shared by port ({@link DatagramPorts}), the wire form of the
 * network's addresses ({@link AddressCodec}) and whether a peer can be reached ({@link PeerReachability}).
 * <p>
 * Every protocol of a network game runs on its own port: the lobby ({@value #LOBBY_PORT}), the lockstep transport ({@value #GAME_PORT}), the
 * transfer of payloads ({@value #TRANSFER_PORT}), a room discovery of its own ({@value #DISCOVERY_PORT}) and the reliable messages of a running
 * game ({@value #MESSAGE_PORT}). The ports below {@value #FIRST_MOD_PORT} are the engine's; a mod's own protocols use the ports
 * {@value #FIRST_MOD_PORT} to {@value DatagramPorts#MAXIMUM_PORT}.
 * <p>
 * The engine runs the same protocols on every network: a local network ({@link org.fogofwarlabs.sc4j.net.udp.LanNetwork}, one UDP socket) and
 * Beacon.Link ({@code beaconlink.api.LinkNetwork} of the module {@code sc4j-beaconlink-api}, the participants of an overlay). A network that
 * does not authenticate its datagrams itself ({@link #isAuthenticated()}) carries a game's datagrams with a tag of the room key
 * ({@link AuthenticatedDatagramLink}).
 * <p>
 * A network is not thread-safe: its owner polls it ({@link #poll()}) on the thread that runs its protocols, and closes it.
 *
 * @param <A> the type of the network's addresses
 */
public interface GameNetwork<A> extends Closeable {
    /**
     * The port of the engine's network lobby.
     */
    int LOBBY_PORT = 1;
    /**
     * The port of the engine's lockstep transport.
     */
    int GAME_PORT = 2;
    /**
     * The port of the engine's transfer of payloads.
     */
    int TRANSFER_PORT = 3;
    /**
     * The port of the room discovery of a network that finds rooms itself.
     */
    int DISCOVERY_PORT = 4;
    /**
     * The port of the reliable messages between the participants of a running game.
     */
    int MESSAGE_PORT = 5;
    /**
     * The first port for a mod's own protocols; the ports below it are the engine's.
     */
    int FIRST_MOD_PORT = 0x10;

    /**
     * @return this machine's address on the network
     */
    @NotNull A getLocalAddress();

    /**
     * @return the wire form of the network's addresses
     */
    @NotNull AddressCodec<A> getAddressCodec();

    /**
     * @return whether the peers can be reached, and the connections to them
     */
    @NotNull PeerReachability<A> getReachability();

    /**
     * Returns the longest datagram a port of the network carries. The length is known from the network's creation, before any port is opened,
     * so a protocol may size its messages first; every port reports the same ({@link DatagramLink#getMaximumDatagramLength()}). A game port
     * that carries the room key tag carries {@value AuthenticatedDatagramLink#TAG_LENGTH} bytes less.
     *
     * @return the longest datagram a port carries, in bytes
     */
    int getMaximumDatagramLength();

    /**
     * @return {@code true} if the network authenticates every datagram of its ports itself (an encrypted channel), {@code false} if any machine that reaches the network's address can send a datagram to a port
     */
    boolean isAuthenticated();


    /**
     * Opens a port of the network: the returned link sends and receives the datagrams of the port. Closing the link closes the port.
     *
     * @param port the port number, {@code 0} to {@value DatagramPorts#MAXIMUM_PORT}
     * @return the port's link
     * @throws IllegalArgumentException if the port number is out of range
     * @throws IllegalStateException    if the port is open already or the network is closed
     */
    @NotNull DatagramLink<A> openPort(int port);

    /**
     * Carries out the network's own work between the protocols' polls: a network over connections maintains them. A network of plain
     * sockets does nothing.
     *
     * @throws IOException if the network fails
     */
    void poll() throws IOException;


    /**
     * Closes the network: its ports and its link. Calling it again does nothing.
     */
    @Override
    void close();
}
