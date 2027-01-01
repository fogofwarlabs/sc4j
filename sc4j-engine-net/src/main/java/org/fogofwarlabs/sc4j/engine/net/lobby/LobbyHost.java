package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.transport.PeerRoute;
import org.fogofwarlabs.sc4j.net.*;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.fogofwarlabs.sc4j.net.discovery.PublishedRoom;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.fogofwarlabs.sc4j.net.discovery.RoomDirectory;
import org.fogofwarlabs.sc4j.net.reliable.MessageFraming;
import org.fogofwarlabs.sc4j.net.reliable.ReliablePort;
import org.fogofwarlabs.sc4j.net.reliable.ReliableStream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/**
 * Hosts a room on a {@link GameNetwork}: the engine's lobby host.
 * <p>
 * A guest whose first lobby message arrives on the network's lobby port ({@link GameNetwork#LOBBY_PORT}) is checked ({@link JoinCheck}) and
 * refused with its {@link JoinRefusal}, or joins with the next peer number as its {@link RoomRules} resolve its join ({@link RoomChange#join()};
 * by default in the first open slot, or it observes); a join the rules refuse is refused as {@link JoinRefusal#ROOM_FULL}. The host keeps the
 * room ({@link RoomState}): it keeps the room its rules resolve for each change of the guests and its own ({@link #request}) that they allow,
 * and for each member that leaves ({@link RoomChange#leave()}), and announces the room to every member after each change. It offers the room's
 * map to the members that miss it ({@link MapExchange}), relays chat lines, removes a member on request ({@link #kick}) and tells every member
 * the network addresses of the others. The game starts only once the rules say the room is ready and every pair of members reach each other
 * ({@link MeshCheck}); the start sends every member the session id, the room key, the participants' addresses and the setup
 * ({@link NetworkGameStart}).
 * <p>
 * On a network that does not authenticate its datagrams itself ({@link GameNetwork#isAuthenticated()}), the room key is
 * {@value AuthenticatedDatagramLink#KEY_LENGTH} random bytes drawn at the start; every datagram of the game and message ports then carries a
 * tag of it ({@link AuthenticatedDatagramLink}). The lobby stream is not encrypted: the key keeps out machines that did not take part in the
 * lobby, not those that see its traffic.
 * <p>
 * A host may publish its room in a {@link RoomDirectory} ({@link #publish}). The host polls the directory, keeps the published description up to
 * date with the room and withdraws it at the start. A {@link RoomChange} that gives the room a description the directory does not take
 * ({@link PublishedRoom#update}) is refused; when a member joins or leaves and the directory does not take the new description, the last taken
 * one stays listed. When the network of the published room checks the guests' password itself ({@link PublishedRoom#isCheckingPassword()}), the
 * host does not check the greeting's password digest.
 * <p>
 * Wire format, every message framed on a {@link ReliableStream} ({@link MessageFraming}), big-endian, starting with its type (one byte); rooms,
 * changes, maps, factions and options as {@link LobbyCodec} writes them:
 * <ul>
 *     <li>greeting (1, guest): the lobby protocol version (two bytes), the guest's {@link SessionIdentity}, its name (modified UTF-8) and the
 *     digest of its password (a one-byte length and the bytes, {@link JoinCheck#digestPassword});</li>
 *     <li>welcome (2, host): the guest's peer number (two bytes);</li>
 *     <li>refusal (3, host): the {@link JoinRefusal} code (one byte) and the host's {@link SessionIdentity}; the host closes the connection;</li>
 *     <li>room (4, host): the room;</li>
 *     <li>change (5, guest): a {@link RoomChange};</li>
 *     <li>map state (6, guest): the map it answers for, its {@link LobbyMapState} code (one byte) and its map progress (one byte, {@code 0} to
 *     {@value RoomMember#COMPLETE_MAP_PROGRESS} percent);</li>
 *     <li>chat (7, guest): the text (modified UTF-8);</li>
 *     <li>chat line (8, host): the writer's peer number (two bytes), its name and the text (modified UTF-8);</li>
 *     <li>kick (9, host): no body; the host closes the connection;</li>
 *     <li>participants (10, host): the members' peer numbers and addresses;</li>
 *     <li>reached (11, guest): the addresses of the other members it reaches;</li>
 *     <li>start (12, host): the session id (four bytes), the room key (a one-byte length, {@code 0} on a network that authenticates its
 *     datagrams itself, and the bytes), the participants' peer numbers and addresses, the setup's length (four bytes) and the
 *     setup in the wire form of the {@link GameSetupCodec}.</li>
 * </ul>
 * The host is not thread-safe and never blocks; its owner polls it ({@link #poll()}) and the network.
 *
 * @param <A> the type of the network's addresses
 */
public final class LobbyHost<A> implements GameLobby<A> {
    /**
     * The peer number of the host.
     */
    public static final int HOST_PEER_NUMBER = 0;

    private static final @NotNull Logger LOGGER = Logger.of(LobbyHost.class);

    /**
     * Holds the host's side of one guest connection: the guest's participant once it was welcomed.
     */
    private static final class Guest<A> {
        private final @NotNull LobbyConnection<A> connection;

        private @Nullable LockstepPeer peer;

        private Guest(@NotNull LobbyConnection<A> connection) {
            this.connection = connection;

            this.peer = null;
        }
    }

    /**
     * Adds a chat line, dropping the oldest one beyond {@value #MAXIMUM_CHAT_LINES}.
     */
    static void addChatLine(@NotNull List<@NotNull RoomChatLine> chat, @NotNull RoomChatLine line) {
        chat.add(line);

        if (chat.size() > MAXIMUM_CHAT_LINES) {
            chat.removeFirst();
        }
    }

    /**
     * Resolves a member's join by the rules, that of the host or of a guest.
     *
     * @return the room with the joining member, or {@code null} if the rules refuse the join or resolve a room without the member
     */
    private static @Nullable RoomState resolveJoin(@NotNull RoomRules rules, @NotNull RoomState room, @NotNull RoomMember joining) {
        RoomChange join = RoomChange.join();

        if (!rules.allows(room, joining, join)) {
            return null;
        }

        RoomState resolved = rules.resolve(room, joining, join);

        return resolved == null || resolved.findMember(joining.getPeer()) == null ? null : resolved;
    }


    private final @NotNull GameNetwork<A> network;
    private final @NotNull LobbyCodec<A> codec;
    private final @NotNull JoinCheck joinCheck;
    private final @NotNull LobbyMaps maps;
    private final @NotNull RoomRules rules;

    private final @NotNull String hostName;
    private final @NotNull String password;

    private final @NotNull ReliablePort<A> port;
    private final @NotNull MapExchange<A> mapExchange;
    private final @NotNull MeshCheck<A> mesh;

    private final @NotNull List<@NotNull Guest<A>> guests;

    private final @NotNull List<@NotNull RoomChatLine> chat;
    private final @NotNull LobbyListeners<A> listeners;

    private final @NotNull LockstepPeer localPeer;
    private @NotNull RoomState room;
    private boolean roomChanged;
    private @NotNull RoomState announcedRoom;

    private @NotNull LobbyState state;
    private @Nullable NetworkGameStart<A> start;

    private int nextPeerNumber;

    private @Nullable RoomDirectory<A> directory;
    private @Nullable PublishedRoom published;
    private @NotNull String roomName;
    private @Nullable RoomDescription refusedDescription;

    private boolean closed;

    /**
     * Creates a {@link LobbyHost} instance that opens a room on a network: the host is the room's first member, peer {@code 0}, with the
     * room's map present. It joins by the rules as a guest does ({@link RoomChange.Join}), by default into the first open slot. The map is offered to
     * the members that miss it.
     *
     * @param network    the network, whose lobby and transfer ports the host opens; the caller polls and closes it
     * @param clock      the clock of the lobby messages' resends and timeouts and of the transfers
     * @param identity   the host's session identity, which every guest must share
     * @param setupCodec the codec of the game setup, which writes the room's maps, factions and options
     * @param maps       the maps of this machine
     * @param rules      the rules of the room
     * @param room       the room without members, on a map this machine has
     * @param hostName   the host's name
     * @param password   the password a guest must give, empty for a public room
     * @throws IOException              if the room's map cannot be read
     * @throws IllegalArgumentException if the room has members or more than {@code 255} slots, this machine does not have its map, or the rules refuse the join of the host
     * @throws IllegalStateException    if the network's lobby or transfer port is open already
     */
    public LobbyHost(@NotNull GameNetwork<A> network, @NotNull NetworkClock clock,
                     @NotNull SessionIdentity identity, @NotNull GameSetupCodec setupCodec, @NotNull LobbyMaps maps,
                     @NotNull RoomRules rules, @NotNull RoomState room,
                     @NotNull String hostName, @NotNull String password) throws IOException {
        if (!room.getMembers().isEmpty() || !maps.hasMap(room.getMap())) {
            throw Exceptions.newIllegalArgumentException("A room opens without members on a map of this machine: {0}", room);
        }

        if (room.getSlots().size() > LobbyCodec.MAXIMUM_SLOT_COUNT) {
            throw Exceptions.newIllegalArgumentException("A room has at most {0} slots, not {1}.",
                                                         LobbyCodec.MAXIMUM_SLOT_COUNT, room.getSlots().size());
        }

        LockstepPeer hostPeer = new LockstepPeer(HOST_PEER_NUMBER);
        RoomState joined = resolveJoin(rules, room, new RoomMember(hostPeer, hostName, false, LobbyMapState.PRESENT));

        if (joined == null) {
            throw Exceptions.newIllegalArgumentException("The rules refuse the join of the host: {0}", room);
        }

        this.network   = network;
        this.codec     = new LobbyCodec<>(setupCodec, network.getAddressCodec());
        this.joinCheck = new JoinCheck(identity, password);
        this.maps      = maps;
        this.rules     = rules;

        this.hostName = hostName;
        this.password = password;

        this.port        = new ReliablePort<>(network.openPort(GameNetwork.LOBBY_PORT), clock, true);
        this.mapExchange = this.openMapExchange(clock);
        this.mesh        = new MeshCheck<>(network.getReachability());

        this.guests = new ArrayList<>();

        this.chat      = new ArrayList<>();
        this.listeners = new LobbyListeners<>();

        this.localPeer     = hostPeer;
        this.room          = joined;
        this.roomChanged   = false;
        this.announcedRoom = this.room;

        this.state = LobbyState.OPEN;
        this.start = null;

        this.nextPeerNumber = HOST_PEER_NUMBER + 1;

        this.directory          = null;
        this.published          = null;
        this.roomName           = "";
        this.refusedDescription = null;

        this.closed = false;

        try {
            this.mapExchange.offer(this.room.getMap());
        } catch (IOException | RuntimeException exception) {
            this.close();

            throw exception;
        }
    }

    /**
     * @return {@code true}: this machine hosts the room
     */
    @Override
    public boolean isHost() {
        return true;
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
     * @return the room
     */
    @Override
    public @NotNull RoomState findRoom() {
        return this.room;
    }

    /**
     * @return the host's member
     */
    @Override
    public @NotNull RoomMember findLocalMember() {
        RoomMember member = this.room.findMember(this.localPeer);

        if (member == null) {
            throw Exceptions.newIllegalStateException("The room {0} has no host.", this.room);
        }

        return member;
    }

    /**
     * @return the room's chat lines this machine received, the oldest first, at most {@value #MAXIMUM_CHAT_LINES}
     */
    @Override
    public @NotNull List<@NotNull RoomChatLine> getChat() {
        return List.copyOf(this.chat);
    }

    /**
     * @return {@code null}: the lobby does not end for its host before the start
     */
    @Override
    public @Nullable LobbyFailure findFailure() {
        return null;
    }

    /**
     * @return the started game, the same on every machine, or {@code null} before the start
     */
    @Override
    public @Nullable NetworkGameStart<A> findStart() {
        return this.start;
    }

    /**
     * @return the rules of the room
     */
    public @NotNull RoomRules getRules() {
        return this.rules;
    }

    /**
     * @return the room the host publishes, or {@code null} if it publishes none
     */
    public @Nullable PublishedRoom findPublishedRoom() {
        return this.published;
    }

    /**
     * @return the exchange of the room's map, for the members' download progress
     */
    public @NotNull MapExchange<A> getMapExchange() {
        return this.mapExchange;
    }

    /**
     * Checks whether the game can start: the room is open, its rules say it is ready ({@link RoomRules#isReadyToStart}) and every pair of guests
     * reach each other.
     *
     * @return {@code true} if the game can start, {@code false} otherwise
     */
    public boolean isReadyToStart() {
        return this.state == LobbyState.OPEN && this.rules.isReadyToStart(this.room) && this.mesh.isComplete(this.findGuestAddresses());
    }

    /**
     * Returns the round trip time to a member's machine: the one the network last measured ({@link PeerReachability#getLatencyEstimate}), or
     * between the host and a guest on a network that measures none, the one their lobby connection measured.
     * <p>
     * Returns the round trip time to a guest at the address of its lobby connection.
     *
     * @param peer the member's participant
     * @return the round trip time, or {@link LatencyEstimate#UNKNOWN} for the host's member, a peer that is no guest and before a measurement
     */
    @Override
    public @NotNull LatencyEstimate getLatencyEstimate(@NotNull LockstepPeer peer) {
        Guest<A> guest = this.findGuest(peer);

        return guest == null ? LatencyEstimate.UNKNOWN : guest.connection.getLatencyEstimate(this.network.getReachability());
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
     * Publishes the room in a directory under a name. The description holds the host's name, the rules' map name
     * ({@link RoomRules#describeMap}), the member count, the capacity and the rules' mod data ({@link RoomRules#describe}), and follows the room
     * with every change and poll. The room's password makes it private, and the start withdraws it. The host polls the directory and closes it
     * with itself; a directory that refuses the room stays the caller's.
     *
     * @param roomDirectory the directory, which the host owns once the room is published in it
     * @param name          the room name
     * @return the published room
     * @throws IllegalArgumentException if the name is empty or the description does not fit the directory's room listing
     * @throws IllegalStateException    if the room is published already or started, or the directory cannot publish another room or is closed
     */
    public @NotNull PublishedRoom publish(@NotNull RoomDirectory<A> roomDirectory, @NotNull String name) {
        if (this.directory != null || this.state != LobbyState.OPEN) {
            throw Exceptions.newIllegalStateException("The room {0} is published already or started.", this.roomName);
        }

        PublishedRoom room = roomDirectory.publish(this.createDescription(name, this.room), this.password);

        this.directory = roomDirectory;
        this.published = room;
        this.roomName  = name;

        return room;
    }

    /**
     * Asks for a change of the room. The host keeps the room its rules resolve for the change ({@link RoomRules#resolve}) at once and announces
     * it, if the rules allow the change and the directory of the published room takes the changed description. A new map must be one of this
     * machine's maps; the host offers it to the members that miss it.
     *
     * @param change the change, not a join or a leave
     * @return {@code true} if the host applied the change, {@code false} if the rules or the directory of the published room refused it
     * @throws IOException              if a message cannot be written or the new map cannot be read
     * @throws IllegalStateException    if the room's game started
     * @throws IllegalArgumentException if the change is a join or a leave, which only the host makes for a guest
     */
    @Override
    public boolean request(@NotNull RoomChange change) throws IOException {
        this.requireOpen();

        if (!change.isRequestable()) {
            throw Exceptions.newIllegalArgumentException("The change {0} is made by the host for a guest.", change);
        }

        if (!this.applyRequest(this.findLocalMember(), change)) {
            return false;
        }

        this.sendRoom();

        return true;
    }

    /**
     * Sends a chat line of the host to every member.
     *
     * @param text the text, at most {@value RoomChatLine#MAXIMUM_TEXT_LENGTH} characters (longer text is cut)
     * @throws IOException           if a message cannot be written
     * @throws IllegalStateException if the room's game started
     */
    @Override
    public void sendChat(@NotNull String text) throws IOException {
        this.requireOpen();
        this.relayChat(this.findLocalMember(), text);
    }

    /**
     * Removes a guest from the room: the guest is told and its connection closes; it leaves the room as the rules resolve its leave
     * ({@link RoomChange#leave()}; by default its slot opens).
     *
     * @param peer the guest's participant
     * @return {@code true} if the room had the guest, {@code false} otherwise
     * @throws IOException           if a message cannot be written
     * @throws IllegalStateException if the room's game started
     */
    public boolean kick(@NotNull LockstepPeer peer) throws IOException {
        this.requireOpen();

        for (Guest<A> guest : this.guests) {
            if (guest.peer == peer && peer != this.localPeer) {
                guest.connection.send(this.codec.createMessage(LobbyCodec.MessageType.KICK, output -> {
                }));
                guest.connection.closeAfterWrites();

                guest.peer = null;

                this.removeMember(guest, peer);
                this.sendRoom();

                return true;
            }
        }

        return false;
    }

    /**
     * Starts the game: builds the setup from the room ({@link RoomRules#createSetup}) and sends every member the session id, the start time
     * (this machine's wall clock), the participants' network addresses and the setup. Every machine plays the game in the session the room's
     * rules name.
     *
     * @param seed the seed of the game's random generator
     * @return the started game at this machine
     * @throws IOException              if a message cannot be written
     * @throws IllegalStateException    if the game started, or the room is not ready ({@link #isReadyToStart()})
     * @throws IllegalArgumentException if the rules' setup is not of the room's map
     */
    public @NotNull NetworkGameStart<A> start(long seed) throws IOException {
        this.requireOpen();

        if (!this.isReadyToStart()) {
            throw Exceptions.newIllegalStateException("A member of the room is not ready, misses the map or does not reach the others.");
        }

        GameSetup setup = this.rules.createSetup(this.room, seed);

        if (!setup.getMap().isSameMap(this.room.getMap())) {
            throw Exceptions.newIllegalArgumentException("The setup is of the map {0}, not of the room's map {1}.",
                                                         setup.getMap().getName(), this.room.getMap().getName());
        }

        List<PeerRoute<A>> routes = this.createRoutes();
        ByteArrayOutputStream setupBytes = new ByteArrayOutputStream();

        this.codec.getSetupCodec().write(setup, new DataOutputStream(setupBytes));

        int sessionId = new SecureRandom().nextInt();
        long startMillis = System.currentTimeMillis();
        byte[] roomKey = this.network.isAuthenticated() ? null : AuthenticatedDatagramLink.createKey();
        byte[] message = this.codec.createMessage(LobbyCodec.MessageType.START, output -> {
            output.writeInt(sessionId);
            output.writeLong(startMillis);
            this.codec.writeRoomKey(roomKey, output);
            this.codec.writeRoutes(routes, output);
            output.writeInt(setupBytes.size());
            output.write(setupBytes.toByteArray());
        });

        this.sendRoom();

        for (Guest<A> guest : this.guests) {
            if (guest.peer != null) {
                guest.connection.send(message);
            }
        }

        NetworkGameStart<A> started = new NetworkGameStart<>(sessionId, roomKey, this.room.getRules(), setup, this.room, routes, this.localPeer)
                .withStartMillis(startMillis);

        this.start = started;
        this.state = LobbyState.STARTED;
        this.updatePublication();

        this.listeners.notifyStart(started);
        this.listeners.notifyState(LobbyState.OPEN, LobbyState.STARTED);

        return started;
    }

    /**
     * Handles the waiting guests and messages: polls the directory of the published room, accepts guests and answers their greetings, applies
     * their changes, takes their map states and reach reports, relays their chat, removes the guests whose connection ended, announces a
     * changed room and updates the published description. Before the start the network disconnects the address of a removed guest, unless
     * the guest closed its connection itself or another open guest connection comes from the same address.
     *
     * @throws IOException if the lobby or transfer port fails
     */
    @Override
    public void poll() throws IOException {
        RoomDirectory<A> roomDirectory = this.directory;

        if (this.closed) {
            return;
        }

        if (roomDirectory != null) {
            roomDirectory.poll();
        }

        this.port.poll();

        for (ReliableStream<A> stream = this.port.accept(); stream != null; stream = this.port.accept()) {
            this.guests.add(new Guest<>(new LobbyConnection<>(stream)));
        }

        for (int index = 0; index < this.guests.size(); ) {
            Guest<A> guest = this.guests.get(index);

            try {
                for (byte[] message : guest.connection.receive()) {
                    this.handleMessage(guest, message);
                }
            } catch (IOException exception) {
                guest.connection.close();
            }

            if (!this.isEnded(guest.connection)) {
                index++;

                continue;
            }

            guest.connection.close();
            this.guests.remove(index);

            if (this.state != LobbyState.STARTED && this.isDisconnectable(guest.connection)) {
                this.network.getReachability().disconnect(guest.connection.getRemote());
            }

            this.removeMember(guest, guest.peer);
        }

        this.mapExchange.poll();

        if (this.roomChanged && this.state == LobbyState.OPEN) {
            this.sendRoom();
        }

        this.updatePublication();
    }

    /**
     * Tests whether a connection ended: closed by either end, failed, or its other end is unreachable on the network.
     */
    private boolean isEnded(@NotNull LobbyConnection<A> connection) {
        return connection.isClosed() || this.network.getReachability().getReachability(connection.getRemote()) == Reachability.UNREACHABLE;
    }

    /**
     * Tests whether the network may close the connection to the other end of an ended guest connection: the guest did not close the connection
     * itself, and no other open guest connection comes from the address.
     */
    private boolean isDisconnectable(@NotNull LobbyConnection<A> ended) {
        if (ended.isClosedByPeer()) {
            return false;
        }

        for (Guest<A> guest : this.guests) {
            if (!guest.connection.isClosed() && guest.connection.getRemote().equals(ended.getRemote())) {
                return false;
            }
        }

        return true;
    }

    /**
     * Removes a guest's reach report and, before the start, the guest's member as the rules resolve its leave: a resolved room that still has
     * the member is replaced by the leave itself.
     */
    private void removeMember(@NotNull Guest<A> guest, @Nullable LockstepPeer peer) {
        RoomMember member = peer == null ? null : this.room.findMember(peer);

        this.mesh.removeReport(guest.connection.getRemote());

        if (member == null || this.state != LobbyState.OPEN) {
            return;
        }

        RoomChange leave = RoomChange.leave();
        RoomState resolved = this.rules.resolve(this.room, member, leave);

        this.room        = resolved == null || resolved.findMember(member.getPeer()) != null ? leave.apply(this.room, member) : resolved;
        this.roomChanged = true;
    }

    private void handleMessage(@NotNull Guest<A> guest, byte @NotNull [] message) throws IOException {
        DataInputStream input = new DataInputStream(new ByteArrayInputStream(message));
        LobbyCodec.MessageType type = this.codec.readType(input);
        LockstepPeer peer = guest.peer;

        if (type == LobbyCodec.MessageType.GREETING && peer == null) {
            this.handleGreeting(guest, input);

            return;
        }

        RoomMember member = peer == null || this.state != LobbyState.OPEN ? null : this.room.findMember(peer);

        if (type == null || member == null) {
            return;
        }

        switch (type) {
            case CHANGE -> {
                RoomChange change = this.codec.readChange(input);

                if (change != null && !change.isHostChange()) {
                    this.applyRequest(member, change);
                }
            }
            case MAP_STATE -> {
                boolean current = this.codec.getSetupCodec().readMap(input).isSameMap(this.room.getMap());
                LobbyMapState mapState = LobbyMapState.find(input.readUnsignedByte());
                int progress = input.readUnsignedByte();
                boolean valid = current && mapState != null && progress <= RoomMember.COMPLETE_MAP_PROGRESS;

                if (valid && (mapState != member.getMapState() || progress != member.getMapProgress())) {
                    this.room        = this.room.withMember(member.withMapState(mapState, progress));
                    this.roomChanged = true;
                }
            }
            case CHAT -> this.relayChat(member, input.readUTF());
            case REACHED -> this.mesh.setReport(guest.connection.getRemote(), this.codec.readAddresses(input));
            default -> {
                // The host's own messages are ignored.
            }
        }
    }

    /**
     * Keeps the room the rules resolve for a change a member asks for, if the rules allow it: a new map must be one of this machine's maps, and
     * the host offers it to the members that miss it. The host's own member keeps the map present.
     *
     * @return {@code true} if the change was applied, {@code false} otherwise
     */
    private boolean applyRequest(@NotNull RoomMember member, @NotNull RoomChange change) throws IOException {
        if (!this.rules.allows(this.room, member, change)) {
            return false;
        }

        RoomState resolved = this.rules.resolve(this.room, member, change);

        if (resolved == null) {
            return false;
        }

        boolean mapChanged = !resolved.getMap().isSameMap(this.room.getMap());

        if (mapChanged && !this.maps.hasMap(resolved.getMap()) || !this.applyChange(resolved)) {
            return false;
        }

        RoomMember local = this.findLocalMember();

        if (local.getMapState() != LobbyMapState.PRESENT) {
            this.room = this.room.withMember(local.withMapState(LobbyMapState.PRESENT));
        }

        if (mapChanged) {
            this.mapExchange.offer(resolved.getMap());
        }

        return true;
    }

    /**
     * Keeps a resolved room, unless it changes the room's description and the directory of the published room refuses the changed one.
     *
     * @return {@code true} if the room was kept, {@code false} otherwise
     */
    private boolean applyChange(@NotNull RoomState changed) {
        if (!this.updateDescription(changed) &&
            !this.createDescription(this.roomName, changed).equals(this.createDescription(this.roomName, this.room))) {
            return false;
        }

        this.room        = changed;
        this.roomChanged = true;

        return true;
    }

    private void handleGreeting(@NotNull Guest<A> guest, @NotNull DataInputStream input) throws IOException {
        int protocolVersion = input.readUnsignedShort();
        SessionIdentity identity;
        String name;
        byte[] passwordDigest;

        try {
            identity       = protocolVersion == JoinCheck.PROTOCOL_VERSION ? SessionIdentity.read(input) : null;
            name           = identity == null ? "" : input.readUTF();
            passwordDigest = identity == null ? new byte[0] : this.codec.readPasswordDigest(input);
        } catch (IOException exception) {
            identity       = null;
            name           = "";
            passwordDigest = new byte[0];
        }

        PublishedRoom published = this.published;
        boolean passwordChecked = published != null && published.isCheckingPassword();
        JoinRefusal refusal = this.joinCheck.check(protocolVersion, identity, passwordDigest, passwordChecked, this.room,
                                                   this.state == LobbyState.OPEN);
        LockstepPeer peer = new LockstepPeer(this.nextPeerNumber);
        RoomState joined = null;

        if (refusal == null && this.nextPeerNumber > LobbyCodec.MAXIMUM_PEER_NUMBER) {
            refusal = JoinRefusal.ROOM_FULL;
        }

        if (refusal == null) {
            joined  = resolveJoin(this.rules, this.room, new RoomMember(peer, name));
            refusal = joined == null ? JoinRefusal.ROOM_FULL : null;
        }

        if (refusal != null) {
            JoinRefusal reason = refusal;

            guest.connection.send(this.codec.createMessage(LobbyCodec.MessageType.REFUSAL, output -> {
                output.writeByte(reason.getCode());
                this.joinCheck.getIdentity().write(output);
            }));
            guest.connection.closeAfterWrites();

            return;
        }

        this.nextPeerNumber++;

        guest.peer       = peer;
        this.room        = joined;
        this.roomChanged = true;

        guest.connection.send(this.codec.createMessage(LobbyCodec.MessageType.WELCOME, output -> output.writeShort(peer.getNumber())));
    }

    private void relayChat(@NotNull RoomMember member, @NotNull String text) throws IOException {
        String cut = text.length() > RoomChatLine.MAXIMUM_TEXT_LENGTH ? text.substring(0, RoomChatLine.MAXIMUM_TEXT_LENGTH) : text;
        RoomChatLine line = new RoomChatLine(member.getPeer(), member.getName(), cut);
        byte[] message = this.codec.createMessage(LobbyCodec.MessageType.CHAT_LINE, output -> {
            output.writeShort(line.getPeer().getNumber());
            output.writeUTF(line.getName());
            output.writeUTF(line.getText());
        });

        addChatLine(this.chat, line);

        for (Guest<A> guest : this.guests) {
            if (guest.peer != null) {
                guest.connection.send(message);
            }
        }

        this.listeners.notifyChat(line);
    }

    /**
     * Sends every member the network addresses of the room's members, then the room, and tells the listeners the announced room.
     */
    private void sendRoom() throws IOException {
        List<PeerRoute<A>> routes = this.createRoutes();
        byte[] participants = this.codec.createMessage(LobbyCodec.MessageType.PARTICIPANTS, output -> this.codec.writeRoutes(routes, output));
        byte[] message = this.codec.createMessage(LobbyCodec.MessageType.ROOM, output -> this.codec.writeRoom(this.room, output));
        RoomState previous = this.announcedRoom;

        this.roomChanged   = false;
        this.announcedRoom = this.room;

        for (Guest<A> guest : this.guests) {
            if (guest.peer != null) {
                guest.connection.send(participants);
                guest.connection.send(message);
            }
        }

        this.listeners.notifyRoom(previous, this.room);
    }

    /**
     * Creates the members' network addresses in the room's order: the host's own address, and every guest's at the address its lobby messages
     * come from.
     */
    private @NotNull List<@NotNull PeerRoute<A>> createRoutes() {
        List<PeerRoute<A>> routes = new ArrayList<>(this.room.getMembers().size());

        for (RoomMember member : this.room.getMembers()) {
            Guest<A> guest = this.findGuest(member.getPeer());

            routes.add(new PeerRoute<>(member.getPeer(), guest == null ? this.network.getLocalAddress() : guest.connection.getRemote()));
        }

        return routes;
    }

    private @NotNull List<A> findGuestAddresses() {
        List<A> addresses = new ArrayList<>(this.guests.size());

        for (Guest<A> guest : this.guests) {
            if (guest.peer != null) {
                addresses.add(guest.connection.getRemote());
            }
        }

        return addresses;
    }

    private @Nullable Guest<A> findGuest(@NotNull LockstepPeer peer) {
        for (Guest<A> guest : this.guests) {
            if (guest.peer == peer) {
                return guest;
            }
        }

        return null;
    }

    private @NotNull RoomDescription createDescription(@NotNull String name, @NotNull RoomState listedRoom) {
        return new RoomDescription(name, this.hostName, this.rules.describeMap(listedRoom),
                                   listedRoom.getMembers().size(), listedRoom.getCapacity(),
                                   this.state != LobbyState.OPEN, false,
                                   this.rules.describe(listedRoom));
    }

    /**
     * Keeps the published description up to date with the room, and withdraws it once the room's game started or the lobby closed.
     */
    private void updatePublication() {
        PublishedRoom room = this.published;

        if (room == null || room.isWithdrawn()) {
            return;
        }

        if (this.state != LobbyState.OPEN) {
            room.withdraw();

            return;
        }

        this.updateDescription(this.room);
    }

    /**
     * Updates the description of the published room, if the host publishes one, to a room's. A description the directory refuses
     * ({@link PublishedRoom#update}) is logged once and leaves the listed description as it is.
     *
     * @return {@code true} if the directory lists the room's description or the host publishes no room, {@code false} otherwise
     */
    private boolean updateDescription(@NotNull RoomState listedRoom) {
        PublishedRoom room = this.published;

        if (room == null || room.isWithdrawn()) {
            return true;
        }

        RoomDescription description = this.createDescription(this.roomName, listedRoom).withPrivate(room.getDescription().isPrivate());

        if (description.equals(room.getDescription())) {
            return true;
        }

        if (description.equals(this.refusedDescription)) {
            return false;
        }

        try {
            room.update(description);
        } catch (IllegalArgumentException exception) {
            this.refusedDescription = description;

            LOGGER.warning("ROOMS: the directory refuses a description of the room {0}: {1}", this.roomName, exception.getMessage());

            return false;
        }

        return true;
    }

    /**
     * Opens the map exchange, closing the lobby port when it cannot be opened.
     */
    private @NotNull MapExchange<A> openMapExchange(@NotNull NetworkClock clock) {
        try {
            return MapExchange.open(this.network, clock, this.maps);
        } catch (RuntimeException exception) {
            IgnoreException.execute(
                    this.port::close
            );

            throw exception;
        }
    }

    private void requireOpen() {
        if (this.state != LobbyState.OPEN) {
            throw Exceptions.newIllegalStateException("The room {0} is not open.", this.room.getMap().getName());
        }
    }

    /**
     * Closes the lobby: every guest connection (the guests are told), the directory, the map exchange and the lobby port. Before the start the
     * guests are disconnected and the listeners hear the closed state; after the start the network game disconnects them
     * ({@link NetworkGame#close()}). A port that cannot be closed is logged and ignored; calling it again
     * does nothing.
     */
    @Override
    public void close() {
        PeerReachability<A> reachability = this.network.getReachability();
        RoomDirectory<A> roomDirectory = this.directory;
        boolean started = this.state == LobbyState.STARTED;
        List<IgnoreException.Callback> closers = new ArrayList<>();

        if (this.closed) {
            return;
        }

        this.closed = true;

        if (!started) {
            this.state = LobbyState.CLOSED;
        }

        for (Guest<A> guest : this.guests) {
            closers.add(guest.connection::close);

            if (!started) {
                closers.add(() -> reachability.disconnect(guest.connection.getRemote()));
            }
        }

        if (roomDirectory != null) {
            closers.add(roomDirectory::close);
        }

        closers.add(this.mapExchange::close);
        closers.add(this.port::close);

        IgnoreException.execute(
                closers.toArray(IgnoreException.Callback[]::new)
        );

        if (!started) {
            this.listeners.notifyState(LobbyState.OPEN, LobbyState.CLOSED);
        }
    }
}
