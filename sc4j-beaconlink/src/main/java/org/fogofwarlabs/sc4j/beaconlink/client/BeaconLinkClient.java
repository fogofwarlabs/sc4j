package org.fogofwarlabs.sc4j.beaconlink.client;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.work.WorkScope;
import org.fogofwarlabs.sc4j.beaconlink.api.*;
import org.fogofwarlabs.sc4j.beaconlink.api.community.CommunitySession;
import org.fogofwarlabs.sc4j.beaconlink.channel.ChannelDatagramUtils;
import org.fogofwarlabs.sc4j.beaconlink.overlay.ChannelOverlay;
import org.fogofwarlabs.sc4j.beaconlink.peer.MeshPeer;
import org.fogofwarlabs.sc4j.beaconlink.peer.bootstrap.KnownNodes;
import org.fogofwarlabs.sc4j.beaconlink.peer.configuration.PeerConfiguration;
import org.fogofwarlabs.sc4j.beaconlink.protocol.ProtocolClock;
import org.fogofwarlabs.sc4j.beaconlink.protocol.coordinate.CoordinateEstimator;
import org.fogofwarlabs.sc4j.beaconlink.protocol.coordinate.NetworkCoordinate;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKey;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.IdentityKeyPair;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.PeerId;
import org.fogofwarlabs.sc4j.beaconlink.protocol.identity.PlayerStamp;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.*;
import org.fogofwarlabs.sc4j.beaconlink.protocol.room.ModFingerprint;
import org.fogofwarlabs.sc4j.beaconlink.protocol.topic.TopicKey;
import org.fogofwarlabs.sc4j.beaconlink.protocol.topic.TopicKind;
import org.fogofwarlabs.sc4j.net.FirewallState;
import org.fogofwarlabs.sc4j.net.LatencyEstimate;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.fogofwarlabs.sc4j.net.nat.firewall.InboundFirewall;
import org.fogofwarlabs.sc4j.net.nat.mapping.PortMapper;
import org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Runs one Beacon.Link session of a client on one datagram endpoint: a {@link NodeSession} per configured node of the run and per best learned peer
 * ({@link NodeSessions}), rooms it publishes in its mod's topic ({@link TopicKey} of the run's mod id) and room searches in that topic (the
 * rooms of the run's {@link SessionIdentity}, by the fingerprint that is its wire form, and of the mod's other versions; {@link ClientRooms}),
 * and {@link PeerChannel}s to other participants ({@link ClientChannels}). The session is one connection of the player's account: its
 * participant is the player and the connection number of the session, which every registration, room, signal and channel names. Several
 * sessions of one account (the launcher, a game, another machine) are registered, host rooms and hold channels side by side, even to each
 * other. The nodes carry only the signals that open a channel; the channel datagrams share the endpoint with the node messages and are told
 * apart by their magic ({@link ChannelDatagramUtils}).
 * <p>
 * The session hands its requests to {@link NodeRequests}. A node datagram is accepted only as the reply to a waiting request or as a signal
 * another participant sent through one of the session's nodes ({@link ClientChannels}), a topic push or a whisper of a registered node. A
 * channel datagram is handed to the channel of its receive number. Anything else is counted and dropped. The nonces of node replies and of
 * signals are remembered apart.
 * <p>
 * The session's home nodes are its first registered nodes, at most {@value HomeNodeListUtils#MAXIMUM_COUNT}: its room advertisements and its
 * presence name them, and a whisper reaches the player through them. A session that joins a room and shares no registered node with the
 * room's host registers at the host's home nodes. The community part ({@link #getCommunity()}, {@link ClientCommunity}) subscribes to its
 * topics at the home nodes, which push it the topics' records ({@code GOSSIP}, {@code IHAVE}) and relay whispers to it ({@code SEALED}).
 * <p>
 * A session may run an embedded peer on its socket ({@link #attachPeer}); the peer's partners observe the address the session's channels
 * use. The session keeps the channel datagrams, the replies to its own waiting requests from the requests' nodes (and to its whispers from
 * the targets' home nodes), the signals and whispers for its key from its registered nodes and the topic pushes of its registered nodes for
 * every topic the peer does not take part in; every other datagram goes to the peer, which checks and counts it. The peer greets the
 * session's nodes as seeds, and the session does not learn the peer's own key as a learned peer.
 * <p>
 * The session ends when the account signs out everywhere else from another connection after this one started: when the sign-out comes in
 * the account's own topic, or when a node refuses its registration for it ({@code SIGNED_OUT}). It then closes its channels, withdraws its
 * rooms, leaves its topics and unregisters, registers nowhere again and reports {@link LinkFailure#SIGNED_OUT}; the owner still closes it.
 * <p>
 * The session estimates the network coordinate of this machine ({@link CoordinateEstimator}) from the round trip times of its requests to its
 * nodes, whose answers to registrations and lookup requests carry the node's coordinate; an embedded peer feeds the same estimator with its
 * own samples. Its room advertisements and presences carry the coordinate once it settled, and the rooms and presences of others give the
 * estimated round trip time to their hosts and players ({@link LatencyEstimate}).
 * <p>
 * The session settles what it knows of its network's direct connections ({@link #getConnectivity()}) from its port mapping and the public
 * addresses its registered nodes observed ({@link ClientReachability}). When the configuration names a firewall, the session checks on a
 * thread of its own whether the firewall lets other machines start connections to the process's executable, logs it and exposes it
 * ({@link #getFirewallState()}, its changes to the listeners in {@link #poll()}); the owner shows it and may ask the user to allow them
 * ({@link #requestFirewallAllow()}).
 * <p>
 * The session is single-threaded: the owner calls {@link #poll()} from its loop.
 */
public final class BeaconLinkClient implements BeaconLinkSession {
    /**
     * The replay window of node replies, signals and pushes, in milliseconds; a chat line may be dated at most this far ahead.
     */
    static final long REPLAY_WINDOW_MILLIS = 30_000L;

    private static final @NotNull Logger LOGGER = Logger.of(BeaconLinkClient.class);
    private static final int DATAGRAMS_PER_POLL = 256;

    /**
     * Creates a {@link ModFingerprint} instance of a run: its participant identity in the identity's wire form.
     *
     * @param identity the run's participant identity
     * @return the created {@link ModFingerprint} instance
     * @throws IllegalArgumentException if the identity's wire form is longer than {@value ModFingerprint#MAXIMUM_LENGTH} bytes or has none
     */
    public static @NotNull ModFingerprint createFingerprint(@NotNull ParticipantIdentity identity) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (DataOutputStream output = new DataOutputStream(bytes)) {
            identity.write(output);
        } catch (IOException exception) {
            throw Exceptions.newIllegalArgumentException(exception, "The participant identity {0} has no wire form.", identity.describe());
        }

        if (bytes.size() > ModFingerprint.MAXIMUM_LENGTH) {
            throw Exceptions.newIllegalArgumentException("The participant identity {0} has {1} bytes in its wire form, more than {2}.",
                                                         identity.describe(), bytes.size(), ModFingerprint.MAXIMUM_LENGTH);
        }

        return ModFingerprint.of(bytes.toByteArray());
    }


    private final @NotNull ClientConfiguration configuration;
    private final @NotNull ProtocolClock clock;
    private final @NotNull RandomGenerator random;
    private final @NotNull SecureRandom keyRandom;

    private final @NotNull IdentityKeyPair keyPair;
    private final @NotNull PlayerStamp stamp;
    private final long connection;
    private final long connectionStartMillis;
    private final @NotNull LinkParticipant participant;

    private final @NotNull ParticipantIdentity identity;
    private final @NotNull ModFingerprint fingerprint;
    private final @NotNull TopicKey topic;

    private final @NotNull DatagramEndpoint endpoint;
    private final @NotNull ByteBuffer receiveBuffer;

    private final @Nullable ClientSetup setup;
    private final @NotNull WorkScope work;

    private final @NotNull CoordinateEstimator coordinates;

    private final @NotNull NodeRequests requests;
    private final @NotNull NodeSessions nodes;
    private final @NotNull ClientRooms rooms;
    private final @NotNull ClientChannels channels;
    private final @NotNull ClientReachability reachability;

    private final @NotNull List<@NotNull LinkSessionListener> listeners;

    private @Nullable ChannelOverlay overlay;
    private @Nullable MeshPeer peer;
    private @Nullable ClientCommunity community;

    private @NotNull FirewallState heardFirewallState;

    private int droppedCount;

    private boolean signedOut;
    private boolean closed;

    /**
     * Creates a {@link BeaconLinkClient} instance; the first {@link #poll()} starts the registrations. The session's nodes are the configured nodes of
     * the known nodes and the best learned peers ({@link KnownNodes#selectPeers}, each counting one failed start until it registers the
     * session). Host names of the list are resolved here; a node listed twice at one address is contacted once. The session's connection
     * starts now: its registrations carry this time. When the configuration names a port mapping, the socket's port is mapped on the router
     * in the background ({@link PortMapper}); a socket on the loopback address only through gateways the mapping configuration names.
     *
     * @param configuration the timings, the community values, the port mapping and the firewall
     * @param clock         the protocol clock of timestamps, resends and expiries
     * @param random        the source of nonces, request numbers and room numbers
     * @param keyPair       the player's key pair
     * @param stamp         the player's stamp of the key, whose name other participants see
     * @param connection    the session's connection number, random and kept for the session's life
     * @param identity      the run's participant identity
     * @param knownNodes    the run's configured nodes and the shared learned peers, which the session records what it finds into
     * @param setup         the run's setup, which keeps the friends, or {@code null} to keep them in memory only
     * @param endpoint      the datagram endpoint; the session closes it
     * @param work          the work scope of the session's port mapping and firewall checks
     * @throws IllegalArgumentException if the stamp is not of the key pair's public key or the participant identity does not fit a fingerprint
     * @throws IllegalStateException    if the work scope is closed
     */
    public BeaconLinkClient(@NotNull ClientConfiguration configuration, @NotNull ProtocolClock clock, @NotNull RandomGenerator random,
                            @NotNull IdentityKeyPair keyPair, @NotNull PlayerStamp stamp, long connection,
                            @NotNull ParticipantIdentity identity,
                            @NotNull KnownNodes knownNodes, @Nullable ClientSetup setup,
                            @NotNull DatagramEndpoint endpoint, @NotNull WorkScope work) {
        if (!stamp.getKey().equals(keyPair.getPublicKey())) {
            throw Exceptions.newIllegalArgumentException("The stamp {0} is not of the key {1}.", stamp, keyPair.getPublicKey());
        }

        this.configuration = configuration;
        this.clock         = clock;
        this.random        = random;
        this.keyRandom     = new SecureRandom();

        this.keyPair               = keyPair;
        this.stamp                 = stamp;
        this.connection            = connection;
        this.connectionStartMillis = clock.getEpochMillis();
        this.participant           = LinkParticipant.of(LinkPlayer.of(keyPair.getPublicKey().getBytes()), connection);

        this.identity    = identity;
        this.fingerprint = createFingerprint(identity);
        this.topic       = TopicKey.of(TopicKind.MOD, identity.getId());

        this.endpoint      = endpoint;
        this.receiveBuffer = ByteBuffer.allocate(Envelope.MAXIMUM_DATAGRAM_LENGTH + 1);

        this.setup = setup;
        this.work  = work;

        this.coordinates = new CoordinateEstimator(random);

        this.requests     = new NodeRequests(this, keyPair, random);
        this.nodes        = new NodeSessions(this, knownNodes, clock.getEpochMillis());
        this.rooms        = new ClientRooms(this, random, this.keyRandom);
        this.channels     = new ClientChannels(this, random, this.keyRandom);
        this.reachability = new ClientReachability(this);

        this.listeners = new ArrayList<>();

        this.overlay   = null;
        this.peer      = null;
        this.community = null;

        this.heardFirewallState = this.reachability.getFirewallState();

        this.droppedCount = 0;

        this.signedOut = false;
        this.closed    = false;

        this.reachability.startFirewallCheck();

        LOGGER.info("BEACON.LINK: session {0} opened with {1} nodes at {2}", this.participant, this.nodes.getAll().size(), this.findLocalAddress());
    }

    /**
     * @return the participant of this session: the player's key and the session's connection number
     */
    @Override
    public @NotNull LinkParticipant getParticipant() {
        return this.participant;
    }

    /**
     * @return the session's nodes in list order: the run's configured nodes, then the learned peers it contacts
     */
    @Override
    public @NotNull List<@NotNull LinkNode> getNodes() {
        return List.copyOf(this.nodes.getAll());
    }

    /**
     * @return {@code true} if a node is registered, so that rooms are listed, hosted and joined, {@code false} otherwise
     */
    @Override
    public boolean isRegistered() {
        return this.nodes.findObservedAddress() != null;
    }

    /**
     * @return the address the first registered node observed for this session, or {@code null} while no node is registered
     */
    @Override
    public @Nullable InetSocketAddress findObservedAddress() {
        return this.nodes.findObservedAddress();
    }

    /**
     * Returns what the session knows of its network's direct connections, from its port mapping and the public addresses its registered nodes
     * observed. {@link #poll()} updates it; once settled, it keeps its last settled value while too few nodes are registered to settle it again.
     *
     * @return the network's direct connectivity
     */
    @Override
    public @NotNull LinkConnectivity getConnectivity() {
        return this.reachability.getConnectivity();
    }

    /**
     * Returns why the session cannot reach Beacon.Link: {@link LinkFailure#SIGNED_OUT} once another connection of the account signed out
     * everywhere else after this one started, {@link LinkFailure#TOO_MANY_CONNECTIONS} when no node registered the session and one of them
     * refused it because it holds the most connections of the account.
     *
     * @return why the session cannot reach Beacon.Link, or {@code null} while a node is registered or still being contacted for the first time
     */
    @Override
    public @Nullable LinkFailure findFailure() {
        return this.signedOut ? LinkFailure.SIGNED_OUT : this.nodes.findFailure();
    }

    /**
     * @return the session's key
     */
    public @NotNull IdentityKey getKey() {
        return this.keyPair.getPublicKey();
    }

    /**
     * @return the run's configured nodes and the shared learned peers the session contacts and records into
     */
    public @NotNull KnownNodes getKnownNodes() {
        return this.nodes.getKnownNodes();
    }

    /**
     * @return the estimator of the network coordinate of the session's host, which an embedded peer feeds as well
     */
    public @NotNull CoordinateEstimator getCoordinates() {
        return this.coordinates;
    }

    /**
     * @return the peer embedded in this session, or {@code null} if none was attached
     */
    public @Nullable MeshPeer findPeer() {
        return this.peer;
    }

    /**
     * @return the number of received datagrams that were dropped: malformed, unexpected, late, forged, replayed, or channel datagrams of no channel
     */
    public int getDroppedCount() {
        return this.droppedCount;
    }

    /**
     * Returns what the firewall does with connections that other machines start to this process's executable: {@link FirewallState#CHECKING}
     * while the rules are read or an allow request runs. May be called from any thread.
     *
     * @return the firewall state of the process's executable
     */
    @Override
    public @NotNull FirewallState getFirewallState() {
        return this.reachability.getFirewallState();
    }

    /**
     * @return the number of sealed datagrams this session passed on between two other participants
     */
    public int getRelayedCount() {
        return this.channels.getRelayedCount();
    }

    /**
     * @return {@code true} if the session was closed ({@link #close()}) and carries nothing more, {@code false} otherwise
     */
    @Override
    public boolean isClosed() {
        return this.closed;
    }

    /**
     * Adds a listener, which hears what happens to the session from the next {@link #poll()} on.
     *
     * @param listener the listener
     */
    @Override
    public void addListener(@NotNull LinkSessionListener listener) {
        this.listeners.add(listener);
    }

    /**
     * Removes a listener. Removing a listener that was not added does nothing.
     *
     * @param listener the listener
     */
    @Override
    public void removeListener(@NotNull LinkSessionListener listener) {
        this.listeners.remove(listener);
    }

    /**
     * @return {@code true} if another connection of the account signed this session out, {@code false} otherwise
     */
    public boolean isSignedOut() {
        return this.signedOut;
    }

    /**
     * @return the session's connection number, which every registration, room and signal of the session carries
     */
    long getConnection() {
        return this.connection;
    }

    /**
     * @return the epoch millisecond at which the session's connection started, which every registration carries
     */
    long getConnectionStartMillis() {
        return this.connectionStartMillis;
    }

    /**
     * @return the session's configuration
     */
    @NotNull ClientConfiguration getConfiguration() {
        return this.configuration;
    }

    /**
     * @return the work scope of the session's port mapping and firewall checks
     */
    @NotNull WorkScope getWork() {
        return this.work;
    }

    /**
     * @return the protocol clock of the session
     */
    @NotNull ProtocolClock getClock() {
        return this.clock;
    }

    /**
     * @return the run's participant identity
     */
    @NotNull ParticipantIdentity getIdentity() {
        return this.identity;
    }

    /**
     * @return the run's setup, which keeps the friends, or {@code null} if the session keeps them in memory only
     */
    @Nullable ClientSetup findSetup() {
        return this.setup;
    }

    /**
     * @return the player's key pair, which signs the session's rooms
     */
    @NotNull IdentityKeyPair getKeyPair() {
        return this.keyPair;
    }

    /**
     * @return the mod fingerprint of the run
     */
    @NotNull ModFingerprint getFingerprint() {
        return this.fingerprint;
    }

    /**
     * @return the topic of the run's mod, in which the session publishes and searches rooms
     */
    @NotNull TopicKey getTopic() {
        return this.topic;
    }

    /**
     * @return the player's stamp
     */
    @NotNull PlayerStamp getStamp() {
        return this.stamp;
    }

    /**
     * @return the name other participants see: the name of the player's stamp
     */
    @NotNull String getDisplayName() {
        return this.stamp.getName();
    }

    /**
     * @return the session's requests to nodes
     */
    @NotNull NodeRequests getRequests() {
        return this.requests;
    }

    /**
     * @return the session's nodes
     */
    @NotNull NodeSessions getNodeSessions() {
        return this.nodes;
    }

    /**
     * @return the session's rooms and room searches
     */
    @NotNull ClientRooms getRooms() {
        return this.rooms;
    }

    /**
     * @return the session's channels to other participants
     */
    @NotNull ClientChannels getChannels() {
        return this.channels;
    }

    /**
     * @return how other participants reach the session: its port mapping, its address candidates and its connectivity
     */
    @NotNull ClientReachability getReachability() {
        return this.reachability;
    }

    /**
     * @return the current time of the protocol clock
     */
    long getEpochMillis() {
        return this.clock.getEpochMillis();
    }

    /**
     * @return the local address of the session's socket, or {@code null} if it is not known
     */
    @Nullable InetSocketAddress findLocalAddress() {
        try {
            return this.endpoint.getLocalAddress().toSocketAddress();
        } catch (IOException exception) {
            return null;
        }
    }

    /**
     * Estimates the round trip time to a host from its network coordinate.
     *
     * @param coordinate the host's settled coordinate from its room advertisement or presence, or {@code null} if it carried none
     * @return the estimate; unknown if the host's or the session's coordinate has not settled
     */
    @NotNull LatencyEstimate estimateLatency(@Nullable NetworkCoordinate coordinate) {
        long roundTripMillis = coordinate == null ? -1L : this.coordinates.estimateRoundTripMillis(coordinate);

        return roundTripMillis < 0L ? LatencyEstimate.UNKNOWN : LatencyEstimate.of(roundTripMillis);
    }

    /**
     * Creates a random lookup target: a node answers it with a sample of the full peers of its routing table.
     *
     * @return the created target
     */
    @NotNull PeerId createRandomTarget() {
        return PeerId.createRandom(this.random);
    }


    /**
     * Receives the waiting datagrams and carries out the due work: registrations and their refresh, resends and timeouts, room publication,
     * refresh and withdrawal, room listings, the work of the channels, and new channels to the overlay's kept participants
     * ({@link LinkOverlay#keepParticipant}); then tells the listeners what changed ({@link LinkSessionListener}). Returns without waiting.
     * <p>
     * A datagram that a handler fails on is dropped and logged; nothing a received datagram causes is thrown into the owner's loop.
     *
     * @throws IOException if the socket fails or the session is closed
     */
    @Override
    public void poll() throws IOException {
        if (this.closed) {
            throw Exceptions.newIOException("The Beacon.Link session {0} is closed.", this.participant);
        }

        long nowMillis = this.clock.getEpochMillis();

        for (int count = 0; count < DATAGRAMS_PER_POLL; count++) {
            this.receiveBuffer.clear();

            NetworkAddress sender = this.endpoint.receive(this.receiveBuffer);

            if (sender == null) {
                break;
            }

            InetSocketAddress source = sender.toSocketAddress();

            try {
                this.handleDatagram(this.receiveBuffer.position(), source, nowMillis);
            } catch (RuntimeException exception) {
                // Drops and logs the datagram; nothing reaches the owner's loop.
                this.countDropped(source);
                LOGGER.exception(LogLevel.ERROR, exception, "Failed to handle a datagram from {0}.", source);
            }
        }

        this.maintain(nowMillis);
        this.notifyFirewallState();
    }

    /**
     * Tells the listeners the firewall state when it changed since they last heard it.
     */
    private void notifyFirewallState() {
        FirewallState previous = this.heardFirewallState;
        FirewallState current = this.reachability.getFirewallState();

        if (current == previous) {
            return;
        }

        this.heardFirewallState = current;

        for (LinkSessionListener listener : List.copyOf(this.listeners)) {
            listener.onFirewallStateChanged(previous, current);
        }
    }

    /**
     * Attaches an embedded peer to the session: the peer runs the node roles on the session's socket, receives the datagrams that are not the
     * session's and is maintained by {@link #poll()}. It greets the session's nodes as seeds, and it feeds the session's coordinate estimator.
     *
     * @param configuration the peer's limits and timings
     * @param peerKeyPair   the peer's key pair, another key than the session's
     * @return the attached peer
     * @throws IllegalArgumentException if the peer key is the session's key
     * @throws IllegalStateException    if the session is closed or already has a peer
     */
    public @NotNull MeshPeer attachPeer(@NotNull PeerConfiguration configuration, @NotNull IdentityKeyPair peerKeyPair) {
        if (peerKeyPair.getPublicKey().equals(this.keyPair.getPublicKey())) {
            throw Exceptions.newIllegalArgumentException("The peer of the session {0} needs a key of its own.", this.participant);
        }

        if (this.closed || this.peer != null) {
            throw Exceptions.newIllegalStateException("The session {0} is closed or already has a peer.", this.participant);
        }

        long proofNonce = PeerId.solveProof(peerKeyPair.getPublicKey(), configuration.getProofDifficulty());
        MeshPeer attached = new MeshPeer(configuration, peerKeyPair, proofNonce, this.coordinates, this.clock, this.random, this::sendDatagram);

        for (NodeSession node : this.nodes.getAll()) {
            InetSocketAddress address = node.findSocketAddress();

            if (address != null) {
                attached.addSeed(address);
            }
        }

        this.peer = attached;
        LOGGER.info("BEACON.LINK: session {0} runs the peer {1}", this.participant, peerKeyPair.getPublicKey());

        return attached;
    }

    /**
     * Starts publishing a room at every registered node; the session refreshes it until it is withdrawn or the session closes. A room with a
     * password is private: its advertisement says so, and its host refuses a room guest that does not prove the password
     * ({@link JoinRefusal#WRONG_PASSWORD}); the password itself is never sent. The advertisement carries the room, host and map names.
     *
     * @param description the room's description; its privacy follows from the password
     * @param password    the password a room guest must prove, empty for a public room
     * @return the published room
     * @throws IllegalArgumentException if a name is longer than the room advertisement allows
     */
    @Override
    public @NotNull HostedRoom publishRoom(@NotNull RoomDescription description, @NotNull String password) {
        return this.rooms.publish(description, password);
    }

    /**
     * Starts a search for the rooms of the run's mod, of every version of it, at every registered node, and at the nodes that register while
     * it runs; the rooms of the run's own session identity are the joinable ones.
     *
     * @return the search
     */
    @Override
    public @NotNull LinkRoomSearch searchRooms() {
        return this.rooms.search();
    }

    /**
     * Opens a channel to another participant, or returns the channel the session already has to it; another connection of the session's own
     * account is a participant like any other. Both participants open the channel to each other; the one with the lower key (of one account,
     * the lower connection number) sends the request through every registered node, the other waits for it.
     *
     * @param peer the other participant
     * @return the channel
     * @throws IllegalArgumentException if the participant is the session's own
     * @throws IllegalStateException    if the session holds the most channels it allows
     */
    @Override
    public @NotNull ParticipantChannel openChannel(@NotNull LinkParticipant peer) {
        return this.channels.open(peer);
    }

    /**
     * Joins a room: opens a channel to the room's host and asks it to let this participant join. The host checks the session identity
     * against its own and refuses a room guest that differs ({@link ChannelFailure#JOIN_REFUSED} with {@link ParticipantChannel#findJoinRefusal()}),
     * a guest of a private room that does not prove its password ({@link JoinRefusal#WRONG_PASSWORD}), a room guest while it holds the most
     * channels it allows ({@link JoinRefusal#ROOM_FULL}), or a room it no longer holds ({@link ChannelFailure#ROOM_NOT_FOUND}). A channel the
     * session already has to the host closes first (an open one tells the host), and the host replaces its own.
     * <p>
     * The join goes to the host's connection that holds the room, whatever other connections the host's account has. When the session shares
     * no registered node with the host, it registers at the host's home nodes named by the room's advertisement.
     *
     * @param room     the room, found by a search
     * @param password the password of a private room, ignored for a public room
     * @return the channel to the host
     * @throws IllegalArgumentException if the room is the session's own
     * @throws IllegalStateException    if the session holds the most channels it allows
     */
    @Override
    public @NotNull ParticipantChannel joinRoom(@NotNull FoundRoom<LinkParticipant> room, @NotNull String password) {
        return this.channels.join(room, password);
    }

    /**
     * Returns the session's community part: its presence, chat channels, whispers, friends and ignore list. It is created at the first call,
     * which finds the account's player stamp (a proof of work, kept in the account's folder after the first time), and closes
     * with the session.
     * <p>
     * The community part is signed with the player's stamp.
     *
     * @return the community part
     * @throws IllegalStateException if the session is closed
     */
    @Override
    public @NotNull CommunitySession getCommunity() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The Beacon.Link session {0} is closed.", this.participant);
        }

        ClientCommunity created = this.community;

        if (created == null) {
            ClientSetup state = this.setup;

            created        = new ClientCommunity(this, this.stamp, this.keyRandom,
                                                 state != null ? state.readFriends() : List.of(), state != null ? state.readIgnored() : List.of());
            this.community = created;
        }

        return created;
    }

    /**
     * Signs the account out everywhere else: every other connection of the account that started before now ends with
     * {@link LinkFailure#SIGNED_OUT} when it learns of it, from the record the session publishes in the account's own topic or from its
     * nodes, which refuse its registration; this session and the connections that start later stay. It starts the community part if it does
     * not run yet, and publishes the record at every registered node and at the nodes that register later. It ends sessions; it does not
     * protect a key someone else holds.
     *
     * @throws IllegalStateException if the session is closed or signed out
     */
    @Override
    public void signOutOtherDevices() {
        if (this.signedOut) {
            throw Exceptions.newIllegalStateException("The Beacon.Link session {0} is signed out.", this.participant);
        }

        ((ClientCommunity) this.getCommunity()).signOutOtherDevices();
    }

    /**
     * Ends the session because another connection of the account signed it out: closes the channels and the overlay, withdraws the rooms,
     * leaves the topics and removes the registrations (all without waiting for answers); the nodes are not contacted again. Calling it again,
     * or on a closed session, does nothing.
     */
    void signOut() {
        if (this.signedOut || this.closed) {
            return;
        }

        this.signedOut = true;
        LOGGER.info("BEACON.LINK: session {0} signed out from another device", this.participant);

        this.endSession();
        this.nodes.markSignedOut();
    }

    /**
     * Asks the user, on a thread of its own, to allow connections that other machines start to this process's executable
     * ({@link InboundFirewall#requestAllow}), then checks the firewall again. Does nothing unless the firewall has no rule for the executable or
     * blocks it. May be called from any thread.
     */
    public void requestFirewallAllow() {
        this.reachability.requestFirewallAllow();
    }

    /**
     * Returns the session's overlay, which carries datagrams by participant over the session's channels for the engine's lobby and lockstep
     * transport and for a mod's own protocols; it is created at the first call and closes with the session.
     *
     * @return the overlay
     * @throws IllegalStateException if the session is closed
     */
    @Override
    public @NotNull LinkOverlay getOverlay() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The Beacon.Link session {0} is closed.", this.participant);
        }

        ChannelOverlay created = this.overlay;

        if (created == null) {
            created      = new ChannelOverlay(this, this.clock);
            this.overlay = created;
        }

        return created;
    }

    /**
     * Sends a datagram from the session's endpoint: a node request, a sealed channel datagram or a datagram of the embedded peer. A send that
     * fails is a lost datagram; the resends, the channels' probes and the gossip handle it. The embedded peer records every target.
     *
     * @param datagram the datagram
     * @param target   the receiver's address
     */
    void sendDatagram(byte @NotNull [] datagram, @NotNull InetSocketAddress target) {
        MeshPeer embedded = this.peer;

        if (embedded != null) {
            embedded.recordContact(target);
        }

        try {
            this.endpoint.send(ByteBuffer.wrap(datagram), NetworkAddress.of(target));
        } catch (IOException exception) {
            LOGGER.debug("BEACON.LINK: cannot send to {0}: {1}", target, exception.getMessage());
        }
    }

    private void handleDatagram(int length, @NotNull InetSocketAddress source, long nowMillis) {
        byte[] data = this.receiveBuffer.array();

        if (ChannelDatagramUtils.isChannelDatagram(data, 0, length)) {
            if (!this.channels.receiveDatagram(data, length, source, nowMillis)) {
                this.countDropped(source);
            }

            return;
        }

        Envelope envelope = length > Envelope.MAXIMUM_DATAGRAM_LENGTH ? null : Envelope.decode(data, length).findEnvelope();
        MeshPeer embedded = this.peer;

        if (embedded != null && (envelope == null || !this.isSessionEnvelope(envelope, source))) {
            embedded.receive(data, length, source);

            return;
        }

        if (envelope != null && !envelope.isReply() && envelope.getKind() == MessageKind.SIGNAL) {
            if (!this.channels.handleSignal(envelope, source, nowMillis)) {
                this.countDropped(source);
            }

            return;
        }

        if (envelope != null && !envelope.isReply() && envelope.getKind() != MessageKind.SIGNAL) {
            this.handleCommunityPush(envelope, source, nowMillis);

            return;
        }

        ClientCommunity communityPart = this.community;

        if (envelope != null && communityPart != null && !this.requests.isWaiting(envelope.getRequestNumber()) &&
            this.requests.isInWindow(envelope.getTimestampMillis(), nowMillis) && communityPart.handleWhisperReply(envelope, source)) {
            return;
        }

        if (envelope == null || !this.requests.handleReply(envelope, source, nowMillis)) {
            this.countDropped(source);
        }
    }

    /**
     * Tells an envelope of the session from one of its embedded peer: a reply to a waiting request of the session from that request's node or
     * to one of its whispers, a signal for the session's key and connection or a whisper for its key from one of its nodes, or a topic push of
     * one of its nodes for a topic the peer does not take part in.
     *
     * @param envelope the envelope
     * @param source   the observed source address
     * @return {@code true} if the envelope is the session's, {@code false} otherwise (it goes to the peer)
     */
    private boolean isSessionEnvelope(@NotNull Envelope envelope, @NotNull InetSocketAddress source) {
        if (envelope.isReply()) {
            ClientCommunity communityPart = this.community;

            return this.requests.isAwaitedReply(envelope, source) || communityPart != null && communityPart.isWhisperReply(envelope, source);
        }

        if (this.nodes.find(source) == null) {
            return false;
        }

        MeshPeer embedded = this.peer;

        return switch (envelope.getBody()) {
            case SignalMessage signal -> signal.getTarget().equals(this.keyPair.getPublicKey()) && signal.getTargetConnection() == this.connection;
            case SealedMessage sealed -> sealed.getTarget().equals(this.keyPair.getPublicKey()) && sealed.getTargetConnection() == this.connection;
            case GossipMessage gossip -> embedded == null || !embedded.isInTopic(gossip.getTopic());
            case IHaveMessage have -> embedded == null || !embedded.isInTopic(have.getTopic());
            default -> false;
        };
    }

    /**
     * Takes a push of a registered node: a topic's records or record IDs for the community part, or a whisper for the session's key. The push
     * must come from the node's address with the node's key (a whisper with its sender's key) inside the replay window and a valid signature;
     * a whisper's nonce is remembered under its sender. Pushes of topics the community part left are dropped quietly.
     *
     * @param envelope  the push's envelope
     * @param source    the observed source address
     * @param nowMillis the protocol clock time
     */
    private void handleCommunityPush(@NotNull Envelope envelope, @NotNull InetSocketAddress source, long nowMillis) {
        NodeSession node = this.nodes.find(source);
        ClientCommunity communityPart = this.community;
        IdentityKey nodeKey = node == null ? null : node.findKey();
        boolean sealed = envelope.getBody() instanceof SealedMessage;

        if (node == null || !node.isRegistered() || communityPart == null || !sealed && !envelope.getSender().equals(nodeKey) ||
            !this.channels.isInWindow(envelope.getTimestampMillis(), nowMillis) || !envelope.isSignatureValid()) {
            this.countDropped(source);

            return;
        }

        boolean taken = switch (envelope.getBody()) {
            case GossipMessage gossip -> communityPart.handleGossip(gossip, nowMillis) == 0;
            case IHaveMessage have -> {
                communityPart.handleIHave(node, have);

                yield true;
            }
            case SealedMessage message -> message.getTarget().equals(this.keyPair.getPublicKey()) &&
                                          message.getTargetConnection() == this.connection &&
                                          this.channels.isNewSignal(envelope, nowMillis) && communityPart.handleSealed(envelope.getSender(), message);
            default -> false;
        };

        if (!taken) {
            this.countDropped(source);
        }
    }

    private void countDropped(@NotNull InetSocketAddress source) {
        this.droppedCount++;
        LOGGER.debug("BEACON.LINK: dropped a datagram from {0}", source);
    }

    private void maintain(long nowMillis) {
        this.requests.maintain(nowMillis);
        this.nodes.maintain(nowMillis);
        this.rooms.maintain(nowMillis);
        this.channels.maintain(nowMillis);

        if (this.overlay != null) {
            this.overlay.maintain();
        }

        if (this.community != null && !this.signedOut) {
            this.community.maintain(nowMillis);
        }

        if (this.peer != null) {
            this.peer.maintain();
        }

        this.reachability.update();
        this.nodes.flushWhenDue(nowMillis);
    }

    /**
     * Closes the channels, withdraws the published rooms, removes the registrations (all without waiting for answers), merges the learned
     * peers into the shared peers file, releases the port mapping (waiting a few seconds at most) and closes the socket, which ends the
     * embedded peer. Calling it again does nothing.
     */
    @Override
    public void close() {
        if (this.closed) {
            return;
        }

        boolean ended = this.signedOut;

        this.closed = true;

        if (!ended) {
            this.endSession();
        }

        this.nodes.flush(this.clock.getEpochMillis());

        if (this.peer != null) {
            LOGGER.info("BEACON.LINK: peer {0} stops: {1}", this.peer.getKey(), this.peer.getStatistics());
        }

        this.reachability.close();

        IgnoreException.execute(
                this.endpoint::close
        );

        LOGGER.info("BEACON.LINK: session {0} closed", this.participant);
    }

    /**
     * Closes the overlay and the channels, withdraws the published rooms, leaves the topics and removes the registrations, all without waiting
     * for answers.
     */
    private void endSession() {
        if (this.overlay != null) {
            this.overlay.close();
        }

        this.channels.close();
        this.rooms.withdrawAll();

        if (this.community != null) {
            this.community.close();
        }

        this.nodes.unregister();
        this.requests.clear();
        this.rooms.clear();
    }
}
