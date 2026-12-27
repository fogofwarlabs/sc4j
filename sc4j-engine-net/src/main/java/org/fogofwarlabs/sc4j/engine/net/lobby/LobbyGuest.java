package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.transport.PeerRoute;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.PeerReachability;
import org.fogofwarlabs.sc4j.net.Reachability;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.fogofwarlabs.sc4j.net.reliable.ReliablePort;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.*;

/**
 * Joins a room on a {@link GameNetwork}: the engine's lobby guest ({@link LobbyHost} has the wire format).
 * <p>
 * The guest greets the host at the join's address once the host is reachable. A host the network cannot reach ends the join, and so does a
 * connection to the host that ends, with the network's refusal if the network checks joins itself ({@link RoomJoin#getRefusal()}). Once
 * welcomed, the guest takes the room the host announces, downloads a missing map ({@link MapExchange}) and reports its map state, connects
 * every other member the host names and reports the ones it reaches ({@link MeshCheck}), and asks the host for changes of the room
 * ({@link #request}). Its listeners ({@link #addListener}) hear the announced rooms, the chat lines, the lobby's state and the start.
 * <p>
 * The guest connects the unreachable members again at most once per {@value #MEMBER_RETRY_MILLIS} ms. When a member of a lower peer
 * number stays unreachable for {@value #MEMBER_TIMEOUT_MILLIS} ms, the guest leaves the room ({@link LobbyFailureKind#MEMBER_UNREACHABLE}). A
 * room the host announces without this member ends the lobby ({@link LobbyFailureKind#CONNECTION_LOST}). The host's start gives the session
 * id, the participants' addresses and the setup ({@link NetworkGameStart}); the host is reached at the address the guest joined.
 * <p>
 * The guest is not thread-safe and never blocks; its owner polls it ({@link #poll()}) and the network.
 *
 * @param <A> the type of the network's addresses
 */
public final class LobbyGuest<A> implements GameLobby<A> {
    /**
     * The time a member of a lower peer number may stay unreachable before the guest leaves the room.
     */
    public static final long MEMBER_TIMEOUT_MILLIS = 10_000L;
    /**
     * The shortest time between two connects of the unreachable members.
     */
    public static final long MEMBER_RETRY_MILLIS = 2000L;

    private final @NotNull GameNetwork<A> network;
    private final @NotNull RoomJoin<A> join;
    private final @NotNull NetworkClock clock;
    private final @NotNull LobbyCodec<A> codec;

    private final @NotNull SessionIdentity identity;
    private final @NotNull String name;

    private final @NotNull ReliablePort<A> port;
    private final @NotNull MapExchange<A> mapExchange;
    private final @NotNull MeshCheck<A> mesh;

    private final @NotNull Map<@NotNull Integer, @NotNull LockstepPeer> peers;
    private final @NotNull Map<@NotNull LockstepPeer, A> meshAddresses;
    private final @NotNull Map<@NotNull LockstepPeer, @NotNull Long> unreachableMillis;
    private long meshRetryMillis;

    private final @NotNull List<@NotNull LobbyChatLine> chat;
    private final @NotNull LobbyListeners<A> listeners;

    private @Nullable LobbyConnection<A> connection;

    private @Nullable LockstepPeer localPeer;
    private @Nullable RoomState room;

    private @NotNull LobbyState state;
    private @Nullable LobbyFailure failure;
    private @Nullable NetworkGameStart<A> start;

    private @Nullable MapReference reportedMap;
    private @NotNull LobbyMapState reportedMapState;
    private int reportedMapProgress;
    private @Nullable Set<A> reportedReach;

    private boolean closed;

    /**
     * Creates a {@link LobbyGuest} instance that joins a room: connects the host, and greets it once it is reachable ({@link #poll()}).
     *
     * @param network    the network, whose lobby and transfer ports the guest opens; the caller polls and closes it
     * @param join       the join of the room, from a room directory or {@link RoomJoin#direct} at a typed address
     * @param clock      the clock of the lobby messages' resends and timeouts and of the transfers
     * @param identity   this machine's session identity
     * @param setupCodec the codec of the game setup, which reads the room's maps, factions and options
     * @param maps       the maps of this machine, which keep a map the host sends
     * @param name       this member's name
     * @throws IllegalStateException if the network's lobby or transfer port is open already or the network cannot connect the host
     */
    public LobbyGuest(@NotNull GameNetwork<A> network, @NotNull RoomJoin<A> join, @NotNull NetworkClock clock,
                      @NotNull SessionIdentity identity, @NotNull GameSetupCodec setupCodec, @NotNull LobbyMaps maps,
                      @NotNull String name) {
        network.getReachability().connect(join.getHost());

        this.network = network;
        this.join    = join;
        this.clock   = clock;
        this.codec   = new LobbyCodec<>(setupCodec, network.getAddressCodec());

        this.identity = identity;
        this.name     = name;

        this.port        = new ReliablePort<>(network.openPort(GameNetwork.LOBBY_PORT), clock, false);
        this.mapExchange = this.openMapExchange(clock, maps);
        this.mesh        = new MeshCheck<>(network.getReachability());

        this.peers             = new HashMap<>();
        this.meshAddresses     = new LinkedHashMap<>();
        this.unreachableMillis = new HashMap<>();
        this.meshRetryMillis   = clock.getMillis() - MEMBER_RETRY_MILLIS;

        this.chat      = new ArrayList<>();
        this.listeners = new LobbyListeners<>();

        this.connection = null;

        this.localPeer = null;
        this.room      = null;

        this.state   = LobbyState.JOINING;
        this.failure = null;
        this.start   = null;

        this.reportedMap         = null;
        this.reportedMapState    = LobbyMapState.UNKNOWN;
        this.reportedMapProgress = 0;
        this.reportedReach       = null;

        this.closed = false;
    }

    /**
     * @return {@code false}: this machine joined the room
     */
    @Override
    public boolean isHost() {
        return false;
    }

    /**
     * @return the network of the lobby
     */
    @Override
    public @NotNull GameNetwork<A> getNetwork() {
        return this.network;
    }

    /**
     * @return the state of the lobby at this machine
     */
    @Override
    public @NotNull LobbyState getLobbyState() {
        return this.state;
    }

    /**
     * @return the room as the host announced it last, or {@code null} while the guest has not heard it
     */
    @Override
    public @Nullable RoomState getRoom() {
        return this.room;
    }

    /**
     * @return this machine's member, or {@code null} until the host welcomed it and announced the room
     */
    @Override
    public @Nullable RoomMember getLocalMember() {
        RoomState current = this.room;
        LockstepPeer local = this.localPeer;

        return current == null || local == null ? null : current.findMember(local);
    }

    /**
     * @return the room's chat lines this machine received, the oldest first, at most {@value #MAXIMUM_CHAT_LINES}
     */
    @Override
    public @NotNull List<@NotNull LobbyChatLine> getChat() {
        return List.copyOf(this.chat);
    }

    /**
     * @return why the lobby ended for this guest before the start, or {@code null} while it did not
     */
    @Override
    public @Nullable LobbyFailure getFailure() {
        return this.failure;
    }

    /**
     * @return why the host refused this guest, or {@code null} if it did not
     */
    public @Nullable JoinRefusal getRefusal() {
        LobbyFailure ended = this.failure;

        return ended == null ? null : ended.getRefusal();
    }

    /**
     * @return the started game, the same on every machine, or {@code null} before the start
     */
    @Override
    public @Nullable NetworkGameStart<A> getStart() {
        return this.start;
    }

    /**
     * @return the exchange of the room's map, for the download progress
     */
    public @NotNull MapExchange<A> getMapExchange() {
        return this.mapExchange;
    }

    /**
     * Returns the round trip time to a member's machine: the one the network last measured ({@link PeerReachability#getRoundTripMillis}), or
     * between the host and a guest on a network that measures none, the one their lobby connection measured.
     * <p>
     * Returns the round trip time to the host at the address of the lobby connection, and to another guest at the address the host named.
     *
     * @param peer the member's participant
     * @return the round trip time in milliseconds, or {@link PeerReachability#UNKNOWN_ROUND_TRIP} for this guest's member, a member the host did not name and before a measurement
     */
    @Override
    public long getRoundTripMillis(@NotNull LockstepPeer peer) {
        LobbyConnection<A> current = this.connection;
        PeerReachability<A> reachability = this.network.getReachability();

        if (peer.getNumber() == LobbyHost.HOST_PEER_NUMBER) {
            return current == null ? PeerReachability.UNKNOWN_ROUND_TRIP : current.getRoundTripMillis(reachability);
        }

        A address = this.meshAddresses.get(peer);

        return address == null ? PeerReachability.UNKNOWN_ROUND_TRIP : reachability.getRoundTripMillis(address);
    }

    /**
     * Adds a listener of the lobby. Listeners are called in the order they were added; a listener added during a notification hears the next one.
     *
     * @param listener the listener
     */
    @Override
    public void addListener(@NotNull LobbyListener<A> listener) {
        this.listeners.add(listener);
    }

    /**
     * Removes a listener that {@link #addListener} added.
     *
     * @param listener the listener
     */
    @Override
    public void removeListener(@NotNull LobbyListener<A> listener) {
        this.listeners.remove(listener);
    }


    /**
     * Sends a change of the room to the host, whose rules decide.
     *
     * @param change the change, not a join or a leave
     * @return {@code true}: the change was sent
     * @throws IOException              if the message cannot be written
     * @throws IllegalStateException    if this machine is not in an open room
     * @throws IllegalArgumentException if the change is a join or a leave, which only the host makes for a guest
     */
    @Override
    public boolean request(@NotNull RoomChange change) throws IOException {
        if (!change.isRequestable()) {
            throw Exceptions.newIllegalArgumentException("The change {0} is made by the host for a guest.", change);
        }

        this.requireConnection().send(this.codec.createMessage(LobbyCodec.MessageType.CHANGE, output -> this.codec.writeChange(change, output)));

        return true;
    }

    /**
     * Sends a chat line to the host, which relays it to every member.
     *
     * @param text the text, at most {@value LobbyChatLine#MAXIMUM_TEXT_LENGTH} characters (longer text is cut)
     * @throws IOException           if the message cannot be written
     * @throws IllegalStateException if this machine is not in an open room
     */
    @Override
    public void sendChat(@NotNull String text) throws IOException {
        String cut = text.length() > LobbyChatLine.MAXIMUM_TEXT_LENGTH ? text.substring(0, LobbyChatLine.MAXIMUM_TEXT_LENGTH) : text;

        this.requireConnection().send(this.codec.createMessage(LobbyCodec.MessageType.CHAT, output -> output.writeUTF(cut)));
    }

    /**
     * Greets the host once it is reachable and handles its messages: the welcome, the refusal, the room, the participants, the chat lines,
     * the kick and the start. Downloads a missing map and reports it, and checks and reports the reach of the other members.
     *
     * @throws IOException if the lobby or transfer port fails
     */
    @Override
    public void poll() throws IOException {
        if (this.closed || this.state == LobbyState.REFUSED || this.state == LobbyState.CLOSED) {
            return;
        }

        LobbyConnection<A> current = this.connection;

        if (current == null && this.state == LobbyState.JOINING) {
            current = this.connectHost();
        }

        if (current == null) {
            return;
        }

        this.port.poll();

        for (byte[] message : current.receive()) {
            this.handleMessage(current, message);
        }

        if (this.state == LobbyState.OPEN) {
            this.mapExchange.poll();
            this.reportMapState(current);
            this.checkMesh(current);
        }

        if ((this.state == LobbyState.JOINING || this.state == LobbyState.OPEN) && this.isEnded(current)) {
            boolean answered = this.state == LobbyState.OPEN || !current.isFailed();
            JoinRefusal refused = this.join.getRefusal();
            LobbyFailureKind kind = answered ? LobbyFailureKind.CONNECTION_LOST : LobbyFailureKind.HOST_UNREACHABLE;

            this.fail(new LobbyFailure(refused == null ? kind : LobbyFailureKind.REFUSED, refused, null, null));
        }
    }

    /**
     * Opens the connection to the host and greets it once the host is reachable. A host that cannot be reached ends the join, with the
     * network's refusal if it refused the join.
     *
     * @return the connection, or {@code null} while the host is not reachable yet or after the join ended
     */
    private @Nullable LobbyConnection<A> connectHost() throws IOException {
        A host = this.join.getHost();
        Reachability reachability = this.network.getReachability().getReachability(host);

        if (reachability == Reachability.UNREACHABLE) {
            JoinRefusal refused = this.join.getRefusal();

            this.fail(new LobbyFailure(refused == null ? LobbyFailureKind.HOST_UNREACHABLE : LobbyFailureKind.REFUSED, refused, null, null));

            return null;
        }

        if (reachability == Reachability.CONNECTING) {
            return null;
        }

        LobbyConnection<A> created = new LobbyConnection<>(this.port.connect(host));
        byte[] passwordDigest = JoinCheck.digestPassword(this.join.getPassword());

        this.connection = created;
        created.send(this.codec.createMessage(LobbyCodec.MessageType.GREETING,
                                              output -> this.codec.writeGreeting(this.identity, this.name, passwordDigest, output)));

        return created;
    }

    private boolean isEnded(@NotNull LobbyConnection<A> current) {
        return current.isClosed() || this.network.getReachability().getReachability(current.getRemote()) == Reachability.UNREACHABLE;
    }

    private void handleMessage(@NotNull LobbyConnection<A> current, byte @NotNull [] message) throws IOException {
        DataInputStream input = new DataInputStream(new ByteArrayInputStream(message));
        LobbyCodec.MessageType type = this.codec.readType(input);

        if (type == LobbyCodec.MessageType.WELCOME && this.state == LobbyState.JOINING) {
            this.localPeer = this.getPeer(input.readUnsignedShort());

            this.changeState(LobbyState.OPEN);
        } else if (type == LobbyCodec.MessageType.REFUSAL && this.state == LobbyState.JOINING) {
            JoinRefusal refused = JoinRefusal.find(input.readUnsignedByte());
            SessionIdentity hostIdentity;

            try {
                hostIdentity = SessionIdentity.read(input);
            } catch (IOException exception) {
                hostIdentity = null;
            }

            this.fail(new LobbyFailure(LobbyFailureKind.REFUSED, refused, hostIdentity, null));
        } else if (type == LobbyCodec.MessageType.ROOM && this.state == LobbyState.OPEN) {
            RoomState announced = this.codec.readRoom(input, this::getPeer);
            RoomState previous = this.room;
            LockstepPeer local = this.localPeer;

            this.room = announced;
            this.listeners.notifyRoom(previous, announced);

            if (local == null || announced.findMember(local) == null) {
                this.fail(new LobbyFailure(LobbyFailureKind.CONNECTION_LOST, null, null, null));
            } else {
                this.mapExchange.request(current.getRemote(), announced.getMap());
            }
        } else if (type == LobbyCodec.MessageType.PARTICIPANTS && this.state == LobbyState.OPEN) {
            this.takeParticipants(this.codec.readRoutes(input, this::getPeer));
        } else if (type == LobbyCodec.MessageType.CHAT_LINE) {
            LockstepPeer writer = this.getPeer(input.readUnsignedShort());
            String writerName = input.readUTF();

            LobbyChatLine line = new LobbyChatLine(writer, writerName, input.readUTF());

            LobbyHost.addChatLine(this.chat, line);
            this.listeners.notifyChat(line);
        } else if (type == LobbyCodec.MessageType.KICK && this.state == LobbyState.OPEN) {
            this.fail(new LobbyFailure(LobbyFailureKind.KICKED, null, null, null));
        } else if (type == LobbyCodec.MessageType.START && this.state == LobbyState.OPEN) {
            NetworkGameStart<A> started = this.readStart(current, input);

            this.start = started;
            this.state = LobbyState.STARTED;
            this.listeners.notifyStart(started);
            this.listeners.notifyState(LobbyState.OPEN, LobbyState.STARTED);
        }
    }

    /**
     * Takes the network addresses of the room's members: connects every other guest (the mesh) and disconnects the guests the host does not name.
     */
    private void takeParticipants(@NotNull List<@NotNull PeerRoute<A>> routes) {
        A local = this.network.getLocalAddress();

        this.meshAddresses.clear();

        for (PeerRoute<A> route : routes) {
            LockstepPeer peer = route.getPeer();

            if (peer.getNumber() != LobbyHost.HOST_PEER_NUMBER && peer != this.localPeer && !route.getAddress().equals(local)) {
                this.meshAddresses.put(peer, route.getAddress());
            }
        }

        this.unreachableMillis.keySet().retainAll(this.meshAddresses.keySet());
        this.mesh.setPeers(this.meshAddresses.values());
    }

    /**
     * Tells the host whether this member has the room's map and how much of it it received when that changed.
     */
    private void reportMapState(@NotNull LobbyConnection<A> current) throws IOException {
        RoomState announced = this.room;
        MapReference requested = this.mapExchange.getRequestedMap();
        LobbyMapState mapState = this.mapExchange.getState();
        int progress = this.mapExchange.getProgress();
        MapReference reported = this.reportedMap;

        if (announced == null || requested == null || !requested.isSameMap(announced.getMap())) {
            return;
        }

        if (reported != null && reported.isSameMap(requested) && mapState == this.reportedMapState && progress == this.reportedMapProgress) {
            return;
        }

        this.reportedMap         = requested;
        this.reportedMapState    = mapState;
        this.reportedMapProgress = progress;
        current.send(this.codec.createMessage(LobbyCodec.MessageType.MAP_STATE, output -> {
            this.codec.getSetupCodec().writeMap(requested, output);
            output.writeByte(mapState.getCode());
            output.writeByte(progress);
        }));
    }

    /**
     * Checks the reach of the other members: connects the unreachable ones again at most once per {@value #MEMBER_RETRY_MILLIS} ms, leaves the
     * room when a member of a lower peer number stayed unreachable for {@value #MEMBER_TIMEOUT_MILLIS} ms, and reports the reached ones
     * when they change.
     */
    private void checkMesh(@NotNull LobbyConnection<A> current) throws IOException {
        LockstepPeer local = this.localPeer;
        RoomState announced = this.room;

        if (local == null) {
            return;
        }

        Set<A> reached = this.mesh.findReachedPeers();
        long now = this.clock.getMillis();
        boolean unreachable = false;

        for (Map.Entry<LockstepPeer, A> entry : this.meshAddresses.entrySet()) {
            LockstepPeer peer = entry.getKey();

            if (reached.contains(entry.getValue())) {
                this.unreachableMillis.remove(peer);

                continue;
            }

            if (!this.mesh.isUnreachable(entry.getValue())) {
                continue;
            }

            long sinceMillis = this.unreachableMillis.computeIfAbsent(peer, ignored -> now);

            unreachable = true;

            if (peer.getNumber() < local.getNumber() && now - sinceMillis >= MEMBER_TIMEOUT_MILLIS) {
                RoomMember member = announced == null ? null : announced.findMember(peer);

                this.fail(new LobbyFailure(LobbyFailureKind.MEMBER_UNREACHABLE, null, null, member == null ? peer.toString() : member.getName()));

                return;
            }
        }

        if (unreachable && now - this.meshRetryMillis >= MEMBER_RETRY_MILLIS) {
            this.meshRetryMillis = now;
            this.mesh.setPeers(this.meshAddresses.values());
        }

        if (!reached.equals(this.reportedReach)) {
            List<A> addresses = List.copyOf(reached);

            this.reportedReach = reached;
            current.send(this.codec.createMessage(LobbyCodec.MessageType.REACHED, output -> this.codec.writeAddresses(addresses, output)));
        }
    }

    private @NotNull NetworkGameStart<A> readStart(@NotNull LobbyConnection<A> current, @NotNull DataInputStream input) throws IOException {
        int sessionId = input.readInt();
        long startMillis = input.readLong();
        byte[] roomKey = this.codec.readRoomKey(input);
        List<PeerRoute<A>> named = this.codec.readRoutes(input, this::getPeer);
        List<PeerRoute<A>> routes = new ArrayList<>(named.size());
        byte[] setupBytes = new byte[input.readInt()];
        RoomState started = this.room;
        LockstepPeer local = this.localPeer;

        input.readFully(setupBytes);

        // The host is reached at the address this machine joined, whatever address it names for itself.
        for (PeerRoute<A> route : named) {
            routes.add(route.getPeer().getNumber() == LobbyHost.HOST_PEER_NUMBER ? new PeerRoute<>(route.getPeer(), current.getRemote()) : route);
        }

        GameSetup setup = this.codec.getSetupCodec().read(new DataInputStream(new ByteArrayInputStream(setupBytes)));

        if (started == null || local == null) {
            throw Exceptions.newIOException("The start came before the welcome and the room.");
        }

        for (PeerRoute<A> route : routes) {
            if (started.findMember(route.getPeer()) == null) {
                throw Exceptions.newIOException("The start names {0}, who is no member.", route.getPeer());
            }
        }

        return new NetworkGameStart<>(sessionId, roomKey, started.getRules(), setup, started, routes, local).withStartMillis(startMillis);
    }

    /**
     * Opens the map exchange, closing the lobby port when it cannot be opened.
     */
    private @NotNull MapExchange<A> openMapExchange(@NotNull NetworkClock clock, @NotNull LobbyMaps maps) {
        try {
            return MapExchange.open(this.network, clock, maps);
        } catch (RuntimeException exception) {
            IgnoreException.execute(
                    this.port::close
            );

            throw exception;
        }
    }

    private @NotNull LockstepPeer getPeer(int number) {
        return this.peers.computeIfAbsent(number, LockstepPeer::new);
    }

    private @NotNull LobbyConnection<A> requireConnection() {
        LobbyConnection<A> current = this.connection;

        if (current == null || this.state != LobbyState.OPEN) {
            throw Exceptions.newIllegalStateException("This machine is not in an open room.");
        }

        return current;
    }

    /**
     * Ends the join: the lobby is refused or closed, the listeners hear it, and later polls do nothing.
     */
    private void fail(@NotNull LobbyFailure ended) {
        LobbyConnection<A> current = this.connection;

        LobbyState previous = this.state;

        this.failure = ended;
        this.state   = ended.getKind() == LobbyFailureKind.REFUSED ? LobbyState.REFUSED : LobbyState.CLOSED;

        if (current != null) {
            current.close();
        }

        this.listeners.notifyState(previous, this.state);
    }

    /**
     * Changes the state of the lobby and tells the listeners.
     */
    private void changeState(@NotNull LobbyState changed) {
        LobbyState previous = this.state;

        this.state = changed;
        this.listeners.notifyState(previous, changed);
    }

    /**
     * Closes the lobby: the connection to the host (the host is told), the map exchange and the lobby port. Before the start the host and the
     * other members are disconnected, the guest leaves the room and the listeners hear the closed state unless the join already ended; after
     * the start the network game disconnects them ({@link NetworkGame#close()}). A port that cannot be closed is logged and ignored; calling it
     * again does nothing.
     */
    @Override
    public void close() {
        PeerReachability<A> reachability = this.network.getReachability();
        LobbyConnection<A> current = this.connection;
        LobbyState previous = this.state;
        boolean started = previous == LobbyState.STARTED;
        boolean ended = started || previous == LobbyState.REFUSED || previous == LobbyState.CLOSED;
        List<IgnoreException.Callback> closers = new ArrayList<>();

        if (this.closed) {
            return;
        }

        this.closed = true;

        if (!ended) {
            this.state = LobbyState.CLOSED;
        }

        if (current != null) {
            closers.add(current::close);
        }

        if (!started) {
            closers.add(this.mesh::disconnectPeers);
            closers.add(() -> reachability.disconnect(this.join.getHost()));
        }

        closers.add(this.mapExchange::close);
        closers.add(this.port::close);

        IgnoreException.execute(
                closers.toArray(IgnoreException.Callback[]::new)
        );

        if (!ended) {
            this.listeners.notifyState(previous, LobbyState.CLOSED);
        }
    }
}
