package org.fogofwarlabs.sc4j.beaconlink.api;

import org.fogofwarlabs.sc4j.net.*;
import org.jetbrains.annotations.NotNull;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;

/**
 * Connects the machines of a game over Beacon.Link: the engine's {@link GameNetwork} on the {@link LinkOverlay} of a
 * {@link BeaconLinkSession}. A machine's network address is its session's {@link LinkParticipant}; the ports are the overlay's, shared by the
 * participants' channels; a peer is reachable while its channel is open and unreachable while it is lost ({@link LinkOverlay#isLost}), its
 * round trip time is the one last measured on its open channel ({@link ParticipantChannel#getDelayMillis()}), and connecting, keeping,
 * releasing and disconnecting a peer adds, keeps, releases and removes its participant in the overlay. The network's poll polls the session.
 * The network reads the session's overlay ({@link BeaconLinkSession#getOverlay}) only when it opens a port or reaches a peer, so a session
 * that carries no datagrams, for example one that only lists rooms, backs a network and its room directory too.
 * <p>
 * The network owns the session: closing the network closes the session. It is used by the session's thread.
 */
public final class LinkNetwork implements GameNetwork<LinkParticipant> {
    /**
     * The wire form of a participant: its {@value LinkParticipant#LENGTH} bytes ({@link LinkParticipant#getBytes()}).
     */
    public static final @NotNull AddressCodec<LinkParticipant> ADDRESS_CODEC = new ParticipantCodec();
    /**
     * The longest datagram a port of every Beacon.Link network carries, in bytes: a channel's payload less the port number. A protocol may size
     * its messages by it before a session exists.
     */
    public static final int MAXIMUM_DATAGRAM_LENGTH = ParticipantChannel.MAXIMUM_PAYLOAD_LENGTH - DatagramPorts.PORT_LENGTH;

    /**
     * Writes and reads a participant as its {@value LinkParticipant#LENGTH} bytes.
     */
    private static final class ParticipantCodec implements AddressCodec<LinkParticipant> {
        /**
         * Writes an address.
         *
         * @param address the address
         * @param output  the output
         * @throws IOException if the output fails
         */
        @Override
        public void write(@NotNull LinkParticipant address, @NotNull DataOutput output) throws IOException {
            output.write(address.getBytes());
        }

        /**
         * Reads an address as {@link #write} wrote it.
         *
         * @param input the input
         * @return the address
         * @throws IOException if the input fails or holds no address of the wire form
         */
        @Override
        public @NotNull LinkParticipant read(@NotNull DataInput input) throws IOException {
            byte[] bytes = new byte[LinkParticipant.LENGTH];

            input.readFully(bytes);

            return LinkParticipant.of(bytes);
        }
    }

    /**
     * Reports the participants' channels of the overlay as the reachability of the network.
     */
    private final class ChannelReachability implements PeerReachability<LinkParticipant> {
        /**
         * Returns whether the peer can be reached now, by its channel: {@link Reachability#REACHABLE} while the channel is open,
         * {@link Reachability#CONNECTING} while it opens, {@link Reachability#UNREACHABLE} otherwise and while a kept peer is lost
         * ({@link LinkOverlay#isLost}).
         *
         * @param peer the peer's address
         * @return whether the peer can be reached now
         */
        @Override
        public @NotNull Reachability getReachability(@NotNull LinkParticipant peer) {
            LinkOverlay overlay = LinkNetwork.this.session.getOverlay();
            ParticipantChannel channel = overlay.getChannel(peer);

            if (channel == null || overlay.isLost(peer)) {
                return Reachability.UNREACHABLE;
            }

            return switch (channel.getState()) {
                case CONNECTING -> Reachability.CONNECTING;
                case OPEN -> Reachability.REACHABLE;
                case CLOSED -> Reachability.UNREACHABLE;
            };
        }

        /**
         * @param peer the peer's address
         * @return {@code true} if the peer's channel goes through a relay, {@code false} otherwise
         */
        @Override
        public boolean isRelayed(@NotNull LinkParticipant peer) {
            ParticipantChannel channel = LinkNetwork.this.session.getOverlay().getChannel(peer);

            return channel != null && channel.isRelayed();
        }

        /**
         * Returns the round trip time last measured on the connection to a peer: the delay last measured on the peer's open channel
         * ({@link ParticipantChannel#getDelayMillis()}).
         *
         * @param peer the peer's address
         * @return the round trip time in milliseconds, or {@link PeerReachability#UNKNOWN_ROUND_TRIP} while the peer is lost or has no measured open channel
         */
        @Override
        public long getRoundTripMillis(@NotNull LinkParticipant peer) {
            LinkOverlay overlay = LinkNetwork.this.session.getOverlay();
            ParticipantChannel channel = overlay.getChannel(peer);

            if (channel == null || channel.getState() != ChannelState.OPEN || overlay.isLost(peer)) {
                return UNKNOWN_ROUND_TRIP;
            }

            long delay = channel.getDelayMillis();

            return delay == ParticipantChannel.UNKNOWN_DELAY ? UNKNOWN_ROUND_TRIP : delay;
        }


        /**
         * Connects a peer: adds its participant to the overlay ({@link LinkOverlay#addParticipant}), which opens a new channel to a participant
         * whose channel closed.
         *
         * @param peer the peer's address
         * @throws IllegalArgumentException if the peer is the session's own participant
         * @throws IllegalStateException    if the overlay is closed or the session holds the most channels it allows
         */
        @Override
        public void connect(@NotNull LinkParticipant peer) {
            LinkNetwork.this.session.getOverlay().addParticipant(peer);
        }

        /**
         * Keeps a peer: keeps its participant in the overlay ({@link LinkOverlay#keepParticipant}).
         *
         * @param peer the peer's address
         * @throws IllegalStateException if the overlay is closed or the session holds the most channels it allows
         */
        @Override
        public void keep(@NotNull LinkParticipant peer) {
            LinkNetwork.this.session.getOverlay().keepParticipant(peer);
        }

        /**
         * Releases a kept peer ({@link LinkOverlay#releaseParticipant}).
         *
         * @param peer the peer's address
         */
        @Override
        public void release(@NotNull LinkParticipant peer) {
            LinkNetwork.this.session.getOverlay().releaseParticipant(peer);
        }

        /**
         * Disconnects a peer: removes its participant from the overlay ({@link LinkOverlay#removeParticipant}).
         *
         * @param peer the peer's address
         */
        @Override
        public void disconnect(@NotNull LinkParticipant peer) {
            LinkNetwork.this.session.getOverlay().removeParticipant(peer);
        }
    }


    private final @NotNull BeaconLinkSession session;
    private final @NotNull ChannelReachability reachability;

    /**
     * Creates a {@link LinkNetwork} instance over a session; the session's overlay is read at the first port or peer.
     *
     * @param session the Beacon.Link session, which the network owns and closes
     */
    public LinkNetwork(@NotNull BeaconLinkSession session) {
        this.session      = session;
        this.reachability = new ChannelReachability();
    }

    /**
     * @return the Beacon.Link session of the network
     */
    public @NotNull BeaconLinkSession getSession() {
        return this.session;
    }

    /**
     * @return this machine's address on the network: the session's participant
     */
    @Override
    public @NotNull LinkParticipant getLocalAddress() {
        return this.session.getParticipant();
    }

    /**
     * @return the wire form of participants ({@link #ADDRESS_CODEC})
     */
    @Override
    public @NotNull AddressCodec<LinkParticipant> getAddressCodec() {
        return ADDRESS_CODEC;
    }

    /**
     * @return the reachability of the participants by their channels
     */
    @Override
    public @NotNull PeerReachability<LinkParticipant> getReachability() {
        return this.reachability;
    }

    /**
     * Returns the longest datagram a port of the network carries. The length is known from the network's creation, before any port is opened,
     * so a protocol may size its messages first; every port reports the same ({@link DatagramLink#getMaximumDatagramLength()}). A game port
     * that carries the room key tag carries {@value AuthenticatedDatagramLink#TAG_LENGTH} bytes less.
     *
     * @return the longest datagram a port carries, in bytes: {@value #MAXIMUM_DATAGRAM_LENGTH}, a channel's payload less the port number
     */
    @Override
    public int getMaximumDatagramLength() {
        return MAXIMUM_DATAGRAM_LENGTH;
    }

    /**
     * @return {@code true}: every channel of the overlay authenticates and encrypts its datagrams
     */
    @Override
    public boolean isAuthenticated() {
        return true;
    }


    /**
     * Opens a port of the overlay ({@link LinkOverlay#openPort}).
     *
     * @param port the port number, {@code 0} to {@value DatagramPorts#MAXIMUM_PORT}
     * @return the port's link
     * @throws IllegalArgumentException if the port number is out of range
     * @throws IllegalStateException    if the port is open already or the network is closed
     */
    @Override
    public @NotNull DatagramLink<LinkParticipant> openPort(int port) {
        return this.session.getOverlay().openPort(port);
    }

    /**
     * Polls the session: its nodes and channels carry out their work.
     *
     * @throws IOException if the session's socket fails
     */
    @Override
    public void poll() throws IOException {
        this.session.poll();
    }

    /**
     * Closes the network with its session, which withdraws its published rooms and closes its channels. Calling it again does nothing.
     */
    @Override
    public void close() {
        this.session.close();
    }
}
