package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.file.GameFileStart;
import org.fogofwarlabs.sc4j.engine.file.GameFileSummary;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.net.transport.DatagramLockstepTransport;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.session.SessionInputsWrapper;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.net.*;
import org.fogofwarlabs.sc4j.net.discovery.*;
import org.fogofwarlabs.sc4j.net.reliable.ReliablePort;
import org.fogofwarlabs.sc4j.net.reliable.ReliableStream;
import org.fogofwarlabs.sc4j.net.test.ManualNetworkClock;
import org.fogofwarlabs.sc4j.net.transfer.ByteArrayTransferSource;
import org.fogofwarlabs.sc4j.net.transfer.TransferSource;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Tests the engine's room lobby on in-memory local networks with a manual clock: joins, refusals, slots, options, chat, map transfer, room
 * listing, the round trip times to the members, the start and rejoins over a network of connections.
 */
final class LobbyTest {
    private static final int DIGEST_LENGTH = 32;
    private static final @NotNull String ENGINE_VERSION = "0.1";
    private static final @NotNull String MOD_ID = "duel";

    private static final int SCOUT_SLOT = 3;
    private static final int FIRST_SLOT = 0;
    private static final int SECOND_SLOT = 1;
    private static final int THIRD_SLOT = 2;
    private static final int NO_MEMBER = -1;

    private static final int FRAME_COUNT = 600;
    private static final int PATROL_TICK = 40;
    private static final int NO_ORDER = -1;

    private static final long ROUND_MILLIS = 5L;
    private static final int ROUND_LIMIT = 20_000;
    private static final @NotNull TransportTimeouts TIMEOUTS = new TransportTimeouts(20L, new WaitingTimes(200L, 0L, 1000L));

    private static final int LARGE_MAP_LENGTH = 5 * 1024 * 1024;
    private static final int MAXIMUM_MAP_LENGTH = 1 << 24;
    private static final @NotNull String MAP_EXTENSION = ".map";

    private static final int STARTING_GOLD = 500;
    private static final @NotNull GameOption<Integer> GOLD = GameOption.of("gold", Integer.class, 100);

    private static final int LISTED_NAME_LENGTH = 16;

    private static final @NotNull LatencyEstimate MEASURED_LATENCY = LatencyEstimate.of(37L);

    /**
     * Tests a condition of the polled lobbies.
     */
    @FunctionalInterface
    private interface Condition {
        boolean isMet() throws IOException;
    }

    /**
     * Holds the maps of one machine in memory and counts the maps it received.
     */
    private static final class MemoryMaps implements LobbyMaps {
        private final @NotNull List<@NotNull MapReference> references;
        private final @NotNull List<byte @NotNull []> contents;

        private int receivedCount;

        private MemoryMaps() {
            this.references = new ArrayList<>();
            this.contents   = new ArrayList<>();

            this.receivedCount = 0;
        }

        @Override
        public boolean hasMap(@NotNull MapReference map) {
            return this.findContents(map) != null;
        }

        @Override
        public @Nullable TransferSource openMap(@NotNull MapReference map) {
            byte[] found = this.findContents(map);

            return found == null ? null : new ByteArrayTransferSource(found);
        }

        @Override
        public @NotNull MapReceiver createReceiver(@NotNull MapReference map) {
            return new MemoryMapReceiver(MAXIMUM_MAP_LENGTH, received -> this.addMap(map, received));
        }

        private byte @Nullable [] findContents(@NotNull MapReference map) {
            for (int index = 0; index < this.references.size(); index++) {
                if (this.references.get(index).isSameMap(map)) {
                    return this.contents.get(index);
                }
            }

            return null;
        }

        private void addMap(@NotNull MapReference map, byte @NotNull [] mapContents) {
            this.references.add(map);
            this.contents.add(mapContents);
            this.receivedCount++;
        }

        private @NotNull MapReference add(@NotNull String name, byte @NotNull [] mapContents) {
            MapReference reference = MapReference.create(name, mapContents);

            this.references.add(reference);
            this.contents.add(mapContents);

            return reference;
        }
    }

    /**
     * Holds the rules of the test rooms: the engine's defaults, with the skirmish setup of the scenario on the duel map.
     */
    private final class ScenarioRules extends StandardRoomRules {
        @Override
        public @NotNull GameSetup createSetup(@NotNull RoomState room, long seed) {
            if (!room.getMap().isSameMap(LobbyTest.this.twinRocks)) {
                return super.createSetup(room, seed);
            }

            try {
                return LobbyTest.this.scenario.createSetup(seed);
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        }
    }

    /**
     * Holds rules that resolve a guest's request of another team into the open slot of that team, and an observe request into no change.
     */
    private static final class TeamPickingRules extends StandardRoomRules {
        @Override
        public @Nullable RoomState resolve(@NotNull RoomState room, @NotNull RoomMember member, @NotNull RoomChange change) {
            RoomMember host = room.findHost();

            if (change instanceof RoomChange.Observe) {
                return null;
            }

            if (!(change instanceof RoomChange.SetTeam team) || host != null && host.getPeer() == member.getPeer()) {
                return change.apply(room, member);
            }

            for (RoomSlot slot : room.getSlots()) {
                if (slot.getState() == SlotState.OPEN && slot.getTeam().equals(team.getTeam())) {
                    return RoomChange.takeSlot(slot).apply(room, member);
                }
            }

            return null;
        }
    }

    /**
     * Holds rules that list a room's map by its title, for the maps that have one.
     */
    private static final class TitledRules extends StandardRoomRules {
        private final @NotNull Map<@NotNull String, @NotNull String> titles;

        private TitledRules(@NotNull Map<@NotNull String, @NotNull String> titles) {
            this.titles = titles;
        }

        @Override
        public @NotNull String describeMap(@NotNull RoomState room) {
            String title = this.titles.get(room.getMap().getName());

            return title == null ? super.describeMap(room) : title;
        }
    }

    /**
     * Holds rules that refuse a join into a room of two members, and give the slot of a member that leaves to a computer.
     */
    private static final class SeatingRules extends StandardRoomRules {
        private static final int MEMBER_LIMIT = 2;

        @Override
        public @Nullable RoomState resolve(@NotNull RoomState room, @NotNull RoomMember member, @NotNull RoomChange change) {
            if (change instanceof RoomChange.Join && room.getMembers().size() >= MEMBER_LIMIT) {
                return null;
            }

            RoomSlot slot = room.findSlot(member);
            RoomState changed = change.apply(room, member);

            if (!(change instanceof RoomChange.Leave) || slot == null) {
                return changed;
            }

            return changed.withSlot(Objects.requireNonNull(changed.findSlot(slot.getIndex())).withState(SlotState.COMPUTER));
        }
    }

    /**
     * Keeps what a lobby tells its listeners, except the rooms, as lines.
     */
    private static final class EventListener implements LobbyListener<NetworkAddress> {
        private final @NotNull List<@NotNull String> events;

        private int roomCount;
        private @Nullable RoomState firstPrevious;

        private EventListener() {
            this.events = new ArrayList<>();

            this.roomCount     = 0;
            this.firstPrevious = null;
        }

        @Override
        public void onRoomChanged(@Nullable RoomState previous, @NotNull RoomState current) {
            if (this.roomCount == 0) {
                this.firstPrevious = previous;
            }

            this.roomCount++;
        }

        @Override
        public void onMemberLeft(@NotNull RoomState room, @NotNull RoomMember member) {
            this.events.add("left " + member.getName());
        }

        @Override
        public void onMemberJoined(@NotNull RoomState room, @NotNull RoomMember member) {
            this.events.add("joined " + member.getName());
        }

        @Override
        public void onChatLine(@NotNull RoomChatLine line) {
            this.events.add("chat " + line.getText());
        }

        @Override
        public void onLobbyStateChanged(@NotNull LobbyState previous, @NotNull LobbyState current) {
            this.events.add(previous + " " + current);
        }

        @Override
        public void onStarted(@NotNull NetworkGameStart<NetworkAddress> start) {
            this.events.add("started");
        }
    }

    /**
     * Holds a local network whose reachability reports blocked peers unreachable and a set round trip time to every peer.
     */
    private static final class BlockingNetwork implements GameNetwork<NetworkAddress> {
        private final @NotNull LanNetwork network;
        private final @NotNull Set<@NotNull NetworkAddress> blocked;

        private @NotNull LatencyEstimate latencyEstimate;

        private BlockingNetwork(@NotNull LanNetwork network) {
            this.network = network;
            this.blocked = new HashSet<>();

            this.latencyEstimate = LatencyEstimate.UNKNOWN;
        }

        @Override
        public @NotNull NetworkAddress getLocalAddress() {
            return this.network.getLocalAddress();
        }

        @Override
        public @NotNull AddressCodec<NetworkAddress> getAddressCodec() {
            return this.network.getAddressCodec();
        }

        @Override
        public @NotNull PeerReachability<NetworkAddress> getReachability() {
            return new PeerReachability<>() {
                @Override
                public @NotNull Reachability getReachability(@NotNull NetworkAddress peer) {
                    return BlockingNetwork.this.blocked.contains(peer) ? Reachability.UNREACHABLE : Reachability.REACHABLE;
                }

                @Override
                public boolean isRelayed(@NotNull NetworkAddress peer) {
                    return false;
                }

                @Override
                public @NotNull LatencyEstimate getLatencyEstimate(@NotNull NetworkAddress peer) {
                    return BlockingNetwork.this.latencyEstimate;
                }

                @Override
                public void connect(@NotNull NetworkAddress peer) {
                }

                @Override
                public void keep(@NotNull NetworkAddress peer) {
                }

                @Override
                public void release(@NotNull NetworkAddress peer) {
                }

                @Override
                public void disconnect(@NotNull NetworkAddress peer) {
                }
            };
        }

        @Override
        public int getMaximumDatagramLength() {
            return this.network.getMaximumDatagramLength();
        }

        @Override
        public boolean isAuthenticated() {
            return this.network.isAuthenticated();
        }


        @Override
        public @NotNull DatagramLink<NetworkAddress> openPort(int port) {
            return this.network.openPort(port);
        }

        @Override
        public void poll() {
        }

        @Override
        public void close() {
            this.network.close();
        }
    }

    /**
     * Holds a datagram a {@link ConnectedNetwork} received and takes later.
     */
    private static final class HeldDatagram {
        private final byte @NotNull [] bytes;
        private final @NotNull NetworkAddress sender;

        private HeldDatagram(byte @NotNull [] bytes, @NotNull NetworkAddress sender) {
            this.bytes  = bytes;
            this.sender = sender;
        }
    }

    /**
     * Holds a local network whose peers are reached over connections: two machines reach each other while the connection of their pair is
     * open, connecting from either machine opens it, disconnecting from either machine closes it for both, and a datagram of a pair without
     * connection is lost. The network holds the datagrams of the senders it is told to hold until {@link #releaseHeld()} takes them one at a
     * time, and loses the stream closes it sends on the lobby port while it is told to.
     */
    private static final class ConnectedNetwork implements GameNetwork<NetworkAddress> {
        /**
         * Reaches the peers of the network by the connections of their pairs.
         */
        private final class PairReachability implements PeerReachability<NetworkAddress> {
            @Override
            public @NotNull Reachability getReachability(@NotNull NetworkAddress peer) {
                return ConnectedNetwork.this.isConnected(peer) ? Reachability.REACHABLE : Reachability.UNREACHABLE;
            }

            @Override
            public boolean isRelayed(@NotNull NetworkAddress peer) {
                return false;
            }

            @Override
            public void connect(@NotNull NetworkAddress peer) {
                ConnectedNetwork.this.connections.add(ConnectedNetwork.this.createPair(peer));
            }

            @Override
            public void keep(@NotNull NetworkAddress peer) {
                this.connect(peer);
            }

            @Override
            public void release(@NotNull NetworkAddress peer) {
            }

            @Override
            public void disconnect(@NotNull NetworkAddress peer) {
                if (ConnectedNetwork.this.connections.remove(ConnectedNetwork.this.createPair(peer))) {
                    ConnectedNetwork.this.disconnected.add(peer);
                }
            }
        }

        /**
         * Carries the datagrams of one port over the connections: a datagram of a pair without connection is lost, a stream close on the lobby
         * port is lost while the network loses them, and a datagram of a held sender waits until the network takes it.
         */
        private final class ConnectedLink implements DatagramLink<NetworkAddress> {
            private final @NotNull DatagramLink<NetworkAddress> link;
            private final int port;

            private final @NotNull ArrayDeque<@NotNull HeldDatagram> held;
            private final @NotNull ArrayDeque<@NotNull HeldDatagram> released;

            private ConnectedLink(@NotNull DatagramLink<NetworkAddress> link, int port) {
                this.link = link;
                this.port = port;

                this.held     = new ArrayDeque<>();
                this.released = new ArrayDeque<>();
            }

            @Override
            public int getMaximumDatagramLength() {
                return this.link.getMaximumDatagramLength();
            }


            @Override
            public void send(@NotNull ByteBuffer datagram, @NotNull NetworkAddress target) throws IOException {
                if (ConnectedNetwork.this.isConnected(target) && !this.isLostClose(datagram)) {
                    this.link.send(datagram, target);
                } else {
                    datagram.position(datagram.limit());
                }
            }

            private boolean isLostClose(@NotNull ByteBuffer datagram) {
                return ConnectedNetwork.this.streamClosesLost && this.port == GameNetwork.LOBBY_PORT && datagram.hasRemaining() &&
                       Byte.toUnsignedInt(datagram.get(datagram.position())) == ReliableStream.CLOSE;
            }

            @Override
            public @Nullable NetworkAddress receive(@NotNull ByteBuffer buffer) throws IOException {
                HeldDatagram taken = this.released.pollFirst();

                if (taken != null && ConnectedNetwork.this.isConnected(taken.sender)) {
                    buffer.put(taken.bytes);

                    return taken.sender;
                }

                int start = buffer.position();
                NetworkAddress sender = this.link.receive(buffer);

                while (sender != null) {
                    if (ConnectedNetwork.this.heldSenders.contains(sender)) {
                        byte[] bytes = new byte[buffer.position() - start];

                        buffer.get(start, bytes);
                        this.held.addLast(new HeldDatagram(bytes, sender));
                    } else if (ConnectedNetwork.this.isConnected(sender)) {
                        return sender;
                    }

                    buffer.position(start);
                    sender = this.link.receive(buffer);
                }

                return null;
            }

            @Override
            public void close() throws IOException {
                this.link.close();
            }
        }


        private final @NotNull LanNetwork network;
        private final @NotNull Set<@NotNull Set<@NotNull NetworkAddress>> connections;
        private final @NotNull PairReachability reachability;
        private final @NotNull List<@NotNull NetworkAddress> disconnected;

        private final @NotNull Set<@NotNull NetworkAddress> heldSenders;
        private final @NotNull List<@NotNull ConnectedLink> links;

        private boolean streamClosesLost;

        private ConnectedNetwork(@NotNull LanNetwork network, @NotNull Set<@NotNull Set<@NotNull NetworkAddress>> connections) {
            this.network      = network;
            this.connections  = connections;
            this.reachability = new PairReachability();
            this.disconnected = new ArrayList<>();

            this.heldSenders = new HashSet<>();
            this.links       = new ArrayList<>();

            this.streamClosesLost = false;
        }

        @Override
        public @NotNull NetworkAddress getLocalAddress() {
            return this.network.getLocalAddress();
        }

        @Override
        public @NotNull AddressCodec<NetworkAddress> getAddressCodec() {
            return this.network.getAddressCodec();
        }

        @Override
        public @NotNull PeerReachability<NetworkAddress> getReachability() {
            return this.reachability;
        }

        @Override
        public int getMaximumDatagramLength() {
            return this.network.getMaximumDatagramLength();
        }

        @Override
        public boolean isAuthenticated() {
            return this.network.isAuthenticated();
        }

        private boolean isConnected(@NotNull NetworkAddress peer) {
            return this.connections.contains(this.createPair(peer));
        }

        /**
         * Sets whether the network loses the stream closes it sends on the lobby port.
         */
        private void setStreamClosesLost(boolean streamClosesLost) {
            this.streamClosesLost = streamClosesLost;
        }


        @Override
        public @NotNull DatagramLink<NetworkAddress> openPort(int port) {
            ConnectedLink link = new ConnectedLink(this.network.openPort(port), port);

            this.links.add(link);

            return link;
        }

        /**
         * Holds the datagrams this network receives from a sender from now on.
         */
        private void hold(@NotNull NetworkAddress sender) {
            this.heldSenders.add(sender);
        }

        /**
         * Takes the oldest held datagram of the first port that holds one: the next receive of the port returns it.
         *
         * @return {@code true} if a datagram was held, {@code false} otherwise
         */
        private boolean releaseHeld() {
            for (ConnectedLink link : this.links) {
                HeldDatagram datagram = link.held.pollFirst();

                if (datagram != null) {
                    link.released.addLast(datagram);

                    return true;
                }
            }

            return false;
        }

        /**
         * Stops holding the datagrams of every sender and takes the held ones in their order.
         */
        private void releaseAll() {
            this.heldSenders.clear();

            while (this.releaseHeld()) {
                // Every held datagram goes to its port.
            }
        }

        private @NotNull Set<@NotNull NetworkAddress> createPair(@NotNull NetworkAddress peer) {
            return Set.of(this.network.getLocalAddress(), peer);
        }

        @Override
        public void poll() {
        }

        @Override
        public void close() {
            this.network.close();
        }
    }

    /**
     * Holds a room directory whose listing takes only the descriptions a check accepts; it searches no rooms. A directory that checks the
     * password tells its rooms' host that the network checked the guests' password.
     */
    private static final class LimitedDirectory implements RoomDirectory<NetworkAddress> {
        private final @NotNull Predicate<@NotNull RoomDescription> listing;
        private final boolean checkingPassword;

        private boolean closed;

        private LimitedDirectory(@NotNull Predicate<@NotNull RoomDescription> listing) {
            this(listing, false);
        }

        private LimitedDirectory(@NotNull Predicate<@NotNull RoomDescription> listing, boolean checkingPassword) {
            this.listing          = listing;
            this.checkingPassword = checkingPassword;

            this.closed = false;
        }

        @Override
        public @NotNull PublishedRoom publish(@NotNull RoomDescription description, @NotNull String password) {
            return new LimitedRoom(this.listing, description.withPrivate(!password.isEmpty()), this.checkingPassword);
        }

        @Override
        public @NotNull RoomSearch<NetworkAddress> search() {
            throw Exceptions.newUnsupportedOperationException("The directory searches no rooms.");
        }

        @Override
        public @NotNull RoomJoin<NetworkAddress> join(@NotNull FoundRoom<NetworkAddress> room, @NotNull String password) {
            return RoomJoin.direct(room.getHost(), password);
        }

        @Override
        public void poll() {
        }

        @Override
        public void close() {
            this.closed = true;
        }
    }

    /**
     * Holds a room a {@link LimitedDirectory} publishes: it takes only the descriptions the directory's check accepts.
     */
    private static final class LimitedRoom implements PublishedRoom {
        private final @NotNull Predicate<@NotNull RoomDescription> listing;
        private final boolean checkingPassword;

        private @NotNull RoomDescription description;
        private boolean withdrawn;

        private LimitedRoom(@NotNull Predicate<@NotNull RoomDescription> listing, @NotNull RoomDescription description, boolean checkingPassword) {
            this.listing          = listing;
            this.checkingPassword = checkingPassword;

            this.description = this.requireListed(description);
            this.withdrawn   = false;
        }

        @Override
        public @NotNull RoomDescription getDescription() {
            return this.description;
        }

        @Override
        public boolean isWithdrawn() {
            return this.withdrawn;
        }

        @Override
        public boolean isCheckingPassword() {
            return this.checkingPassword;
        }


        @Override
        public void update(@NotNull RoomDescription changed) {
            this.description = this.requireListed(changed.withPrivate(this.description.isPrivate()));
        }

        @Override
        public void withdraw() {
            this.withdrawn = true;
        }

        private @NotNull RoomDescription requireListed(@NotNull RoomDescription listed) {
            if (!this.listing.test(listed)) {
                throw Exceptions.newIllegalArgumentException("The listing does not take the room {0}.", listed);
            }

            return listed;
        }
    }

    private static @NotNull SessionIdentity createIdentity(@NotNull String version, int content) {
        byte[] digest = new byte[DIGEST_LENGTH];

        digest[0] = (byte) content;

        return SessionIdentity.of(ENGINE_VERSION, MOD_ID, SemanticVersion.parse(version), digest, new byte[DIGEST_LENGTH]);
    }

    private static @NotNull RoomSlot requireSlot(@NotNull GameLobby<?> lobby, int index) {
        return Objects.requireNonNull(Objects.requireNonNull(lobby.findRoom()).findSlot(index));
    }

    private static int findMemberNumber(@NotNull GameLobby<?> lobby, int slotIndex) {
        LockstepPeer member = requireSlot(lobby, slotIndex).findMember();

        return member == null ? NO_MEMBER : member.getNumber();
    }

    private static @Nullable RoomMember findMember(@NotNull GameLobby<?> lobby, int peerNumber) {
        RoomState room = lobby.findRoom();

        if (room == null) {
            return null;
        }

        for (RoomMember member : room.getMembers()) {
            if (member.getPeer().getNumber() == peerNumber) {
                return member;
            }
        }

        return null;
    }


    private final @NotNull LockstepGameScenario scenario;
    private final @NotNull GameSetupCodec codec;

    private final @NotNull MemoryMaps hostMaps;
    private final @NotNull MapReference twinRocks;

    private final @NotNull InMemoryDatagramNetwork memory;
    private final @NotNull ManualNetworkClock clock;

    private final @NotNull List<@NotNull GameNetwork<NetworkAddress>> networks;
    private final @NotNull List<@NotNull GameLobby<NetworkAddress>> lobbies;

    LobbyTest() throws IOException {
        this.scenario = new LockstepGameScenario();
        this.codec    = new GameSetupCodec(List.of(this.scenario.getScenario().getWardens(), this.scenario.getScenario().getRaiders()),
                                           List.of(GOLD));

        this.hostMaps  = new MemoryMaps();
        this.twinRocks = this.scenario.createSetup(LockstepGameScenario.SEED).getMap();

        this.memory = new InMemoryDatagramNetwork();
        this.clock  = new ManualNetworkClock();

        this.networks = new ArrayList<>();
        this.lobbies  = new ArrayList<>();

        this.hostMaps.add(this.twinRocks.getName(), MapTestResources.read(MapTestResources.TWIN_ROCKS));
    }

    @AfterEach
    void close() {
        for (GameLobby<NetworkAddress> lobby : this.lobbies) {
            lobby.close();
        }

        for (GameNetwork<NetworkAddress> network : this.networks) {
            network.close();
        }
    }

    @Test
    void a_started_game_reaches_the_guest_and_runs_the_same_state_hash_every_tick_as_in_memory() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        LobbyHost<NetworkAddress> host = this.host(identity, List.of(RoomSlot.open(SCOUT_SLOT, Team.of(0), SCOUT_SLOT)), 2, "");
        LobbyGuest<NetworkAddress> guest = this.join(host, identity, this.hostMaps, "");

        this.pollUntil(() -> guest.findRoom() != null && guest.findRoom().getMembers().size() == 2);

        RoomMember guestMember = guest.findLocalMember();
        RoomState room = host.findRoom();

        Assertions.assertEquals(LobbyState.OPEN, guest.getLobbyState());
        Assertions.assertNotNull(guestMember);
        Assertions.assertTrue(room.isObserver(room.getMembers().get(1)), "the guest observes: the room's one slot is the host's");
        Assertions.assertEquals(SCOUT_SLOT, Objects.requireNonNull(room.findSlot(host.findLocalMember())).getIndex());
        Assertions.assertFalse(host.request(RoomChange.takeSlot(requireSlot(host, SCOUT_SLOT))), "the slot is not open");

        guest.request(RoomChange.ready(true));
        host.request(RoomChange.ready(true));
        this.pollUntil(host::isReadyToStart);

        NetworkGameStart<NetworkAddress> hostStart = host.start(LockstepGameScenario.SEED);

        this.pollUntil(() -> guest.getLobbyState() == LobbyState.STARTED);

        NetworkGameStart<NetworkAddress> guestStart = guest.findStart();

        Assertions.assertNotNull(guestStart);
        Assertions.assertEquals(hostStart.getSessionId(), guestStart.getSessionId());
        Assertions.assertTrue(hostStart.isAuthenticatedByRoomKey(), "the game datagrams of a local network carry the room key tag");
        Assertions.assertTrue(guestStart.isAuthenticatedByRoomKey());
        Assertions.assertEquals(LockstepGameScenario.SEED, guestStart.getSetup().getSeed());
        Assertions.assertEquals(hostStart.getSetup().getPlayers(), guestStart.getSetup().getPlayers());
        Assertions.assertEquals(host.getNetwork().getLocalAddress(), guestStart.getRoutes().getFirst().getAddress());
        Assertions.assertEquals(guest.getNetwork().getLocalAddress(), hostStart.getRoutes().get(1).getAddress());

        Game recordedGame = this.scenario.createGame(guestStart.getSetup());
        GameFileStart fileStart = guestStart.createFileStart(recordedGame);

        Assertions.assertEquals(room.getMembers().stream().map(RoomMember::getName).toList(),
                                fileStart.getMembers().stream().map(GameFileStart.Member::getName).toList(), "the members in peer order");
        Assertions.assertSame(recordedGame.getPlayer(SCOUT_SLOT), fileStart.getMembers().getFirst().findPlayer());
        Assertions.assertTrue(fileStart.getMembers().get(1).isObserver());
        Assertions.assertSame(guestStart.getRules(), fileStart.findRules());
        Assertions.assertNotEquals(GameFileSummary.NO_RECORDING_TIME, hostStart.getStartMillis(), "the host's start holds its start time");
        Assertions.assertEquals(hostStart.getStartMillis(), guestStart.getStartMillis(), "every machine takes the host's start time");
        Assertions.assertEquals(hostStart.getStartMillis(), fileStart.getRecordingMillis(), "the replay records the start time");

        NetworkGameStart<NetworkAddress> rebuilt = new NetworkGameStart<>(guestStart.getSessionId(), null, guestStart.getRules(),
                                                                          guestStart.getSetup(), guestStart.getRoom(), guestStart.getRoutes(),
                                                                          guestStart.getLocalPeer());
        LockstepPeer unrouted = new LockstepPeer(guestStart.getRoutes().size());

        Assertions.assertFalse(rebuilt.isAuthenticatedByRoomKey(), "a start built without a room key leaves the datagrams to the network");
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> new NetworkGameStart<>(guestStart.getSessionId(), null, guestStart.getRules(), guestStart.getSetup(),
                                                             guestStart.getRoom(), guestStart.getRoutes(), unrouted));

        DatagramLockstepTransport<NetworkAddress> hostTransport = hostStart.createTransport(host.getNetwork(), this.clock, TIMEOUTS);
        DatagramLockstepTransport<NetworkAddress> guestTransport = guestStart.createTransport(guest.getNetwork(), this.clock, TIMEOUTS);
        List<LockstepGameScenario.Machine> machines = List.of(this.createMachine(hostStart, hostTransport, PATROL_TICK),
                                                              this.createMachine(guestStart, guestTransport, NO_ORDER));

        LockstepGameScenario.run(machines, FRAME_COUNT, () -> {
            this.clock.advance(ROUND_MILLIS);
            hostTransport.poll();
            guestTransport.poll();
        });

        Assertions.assertEquals(this.runInMemory(), machines.get(0).getTickHashes());
        Assertions.assertEquals(machines.get(0).getTickHashes(), machines.get(1).getTickHashes());
        Assertions.assertEquals(1, machines.get(1).getExecuted());
    }

    @Test
    void a_guest_receives_a_large_missing_map_by_transfer_and_the_host_starts_once_every_member_is_ready() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        byte[] largeContents = new byte[LARGE_MAP_LENGTH];

        new SplittableRandom(LockstepGameScenario.SEED).nextBytes(largeContents);

        MapReference large = this.hostMaps.add("large plains", largeContents);
        MemoryMaps guestMaps = new MemoryMaps();
        LobbyHost<NetworkAddress> host = this.host(identity, this.createDuelSlots(), 2, "");
        LobbyGuest<NetworkAddress> guest = this.join(host, identity, guestMaps, "");

        this.pollUntil(() -> this.findMapState(host, 1) == LobbyMapState.PRESENT);

        Assertions.assertEquals(1, guestMaps.receivedCount);
        Assertions.assertTrue(guestMaps.hasMap(this.twinRocks));

        guest.request(RoomChange.faction(requireSlot(guest, SECOND_SLOT), this.scenario.getScenario().getRaiders()));
        guest.request(RoomChange.ready(true));
        this.pollUntil(() -> host.findRoom().getMembers().get(1).isReady());

        Assertions.assertSame(this.scenario.getScenario().getRaiders(), Objects.requireNonNull(host.findRoom().findSlot(SECOND_SLOT)).findFaction());
        Assertions.assertFalse(host.isReadyToStart());
        Assertions.assertThrows(IllegalStateException.class, () -> host.start(LockstepGameScenario.SEED));

        // A new map clears every ready flag; the guest receives it over the transfer port, larger than any lobby message.
        Assertions.assertTrue(host.request(RoomChange.map(large)));
        Assertions.assertFalse(host.request(RoomChange.map(MapReference.create("unknown", new byte[1]))), "the host has no such map");

        this.pollUntil(() -> this.findMapState(host, 1) == LobbyMapState.PRESENT);

        Assertions.assertEquals(2, guestMaps.receivedCount);
        Assertions.assertArrayEquals(largeContents, guestMaps.findContents(large));
        Assertions.assertFalse(host.findRoom().getMembers().get(1).isReady());

        guest.request(RoomChange.ready(true));
        host.request(RoomChange.ready(true));
        this.pollUntil(host::isReadyToStart);
        host.start(LockstepGameScenario.SEED);
        this.pollUntil(() -> guest.getLobbyState() == LobbyState.STARTED);

        NetworkGameStart<NetworkAddress> guestStart = guest.findStart();

        Assertions.assertNotNull(guestStart);
        Assertions.assertTrue(large.isSameMap(guestStart.getSetup().getMap()));
        Assertions.assertSame(this.scenario.getScenario().getRaiders(), guestStart.getSetup().getPlayers().get(SECOND_SLOT).findFaction());
        Assertions.assertEquals(ControllerKind.HUMAN, guestStart.getSetup().getPlayers().get(SECOND_SLOT).getControllerKind());
    }

    @Test
    void a_guest_with_folder_maps_saves_the_missing_map_and_has_it_in_the_next_room(@TempDir @NotNull Path folder) throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        MapFolders folders = MapFolders.of(List.of(LocalFolder.of(folder)), MapFolders.DOWNLOAD_FOLDER);
        LobbyHost<NetworkAddress> host = this.host(identity, this.createDuelSlots(), 3, "");

        this.join(host, identity, new FolderLobbyMaps(folders, MAP_EXTENSION), "");
        this.pollUntil(() -> this.findMapState(host, 1) == LobbyMapState.PRESENT);

        Path saved = folder.resolve(MapFolders.DOWNLOAD_FOLDER).resolve(this.twinRocks.getName() + MAP_EXTENSION);

        Assertions.assertArrayEquals(MapTestResources.read(MapTestResources.TWIN_ROCKS), Files.readAllBytes(saved));

        this.join(host, identity, new FolderLobbyMaps(folders, MAP_EXTENSION), "");
        this.pollUntil(() -> this.findMapState(host, 2) == LobbyMapState.PRESENT);

        try (Stream<Path> files = Files.list(saved.getParent())) {
            Assertions.assertEquals(List.of(saved), files.toList(), "the next guest finds the saved map");
        }
    }

    @Test
    void members_take_slots_and_observe_and_the_host_alone_changes_slots_options_and_rules() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        LobbyHost<NetworkAddress> host = this.host(identity, this.createDuelSlots(), 3, "");
        LobbyGuest<NetworkAddress> first = this.join(host, identity, this.hostMaps, "");

        this.pollUntil(() -> first.findRoom() != null && first.findRoom().getMembers().size() == 2);

        Assertions.assertEquals(SlotState.HUMAN, Objects.requireNonNull(host.findRoom().findSlot(SECOND_SLOT)).getState(),
                                "a guest takes the first open slot");

        first.request(RoomChange.observe());
        this.pollUntil(() -> Objects.requireNonNull(first.findRoom()).isObserver(Objects.requireNonNull(first.findLocalMember())));

        host.request(RoomChange.slotState(requireSlot(host, SECOND_SLOT), SlotState.COMPUTER));
        this.pollUntil(() -> Objects.requireNonNull(first.findRoom().findSlot(SECOND_SLOT)).getState() == SlotState.COMPUTER);

        LobbyGuest<NetworkAddress> second = this.join(host, identity, this.hostMaps, "");

        this.pollUntil(() -> second.findRoom() != null && second.findRoom().getMembers().size() == 3);

        Assertions.assertTrue(host.findRoom().isObserver(host.findRoom().getMembers().get(2)), "no slot is open for the second guest");

        first.request(RoomChange.takeSlot(requireSlot(first, SECOND_SLOT)));
        first.request(RoomChange.slotState(requireSlot(first, SECOND_SLOT), SlotState.OPEN));
        host.request(RoomChange.option(GOLD, STARTING_GOLD));
        host.request(RoomChange.rules(SessionRules.TICK_STAMPED_DEFAULTS));
        this.pollUntil(() -> Objects.requireNonNull(second.findRoom()).getOptions().get(GOLD) == STARTING_GOLD &&
                             second.findRoom().getRules().findTurnSchedule() == null);

        Assertions.assertEquals(SlotState.COMPUTER, Objects.requireNonNull(host.findRoom().findSlot(SECOND_SLOT)).getState(),
                                "a guest neither takes a computer slot nor changes its state");

        host.request(RoomChange.slotState(requireSlot(host, SECOND_SLOT), SlotState.OPEN));
        first.request(RoomChange.takeSlot(requireSlot(first, SECOND_SLOT)));
        this.pollUntil(() -> Objects.requireNonNull(second.findRoom().findSlot(SECOND_SLOT)).findMember() ==
                             second.findRoom().getMembers().get(1).getPeer());

        GameSetup setup = host.findRoom().createSetup(LockstepGameScenario.SEED);

        Assertions.assertEquals(STARTING_GOLD, setup.getOptions().get(GOLD), "the room's options go into the setup");
        Assertions.assertEquals(2, setup.getPlayers().size());
        Assertions.assertFalse(host.request(RoomChange.color(requireSlot(host, FIRST_SLOT), SECOND_SLOT)), "two slots do not share a color");
        Assertions.assertThrows(IllegalStateException.class,
                                () -> new LobbyGuest<>(host.getNetwork(), RoomJoin.direct(host.getNetwork().getLocalAddress(), ""),
                                                       this.clock, identity, this.codec, this.hostMaps, "again"),
                                "a network has one lobby");
    }

    @Test
    void guests_of_another_mod_version_with_a_wrong_password_of_a_full_or_started_room_are_refused() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        LobbyHost<NetworkAddress> host = this.host(identity, List.of(RoomSlot.open(SCOUT_SLOT, Team.of(0), SCOUT_SLOT)), 2, "secret");
        LobbyGuest<NetworkAddress> newer = this.join(host, createIdentity("1.0.1", 1), this.hostMaps, "secret");
        LobbyGuest<NetworkAddress> changed = this.join(host, createIdentity("1.0.0", 2), this.hostMaps, "secret");
        LobbyGuest<NetworkAddress> wrong = this.join(host, identity, this.hostMaps, "guess");

        this.pollUntil(() -> newer.getLobbyState() == LobbyState.REFUSED && changed.getLobbyState() == LobbyState.REFUSED &&
                             wrong.getLobbyState() == LobbyState.REFUSED);

        LobbyFailure failure = newer.findFailure();

        Assertions.assertEquals(JoinRefusal.MOD_VERSION, newer.findRefusal());
        Assertions.assertEquals(JoinRefusal.MOD_CONTENT, changed.findRefusal());
        Assertions.assertEquals(JoinRefusal.WRONG_PASSWORD, wrong.findRefusal());
        Assertions.assertNotNull(failure);
        Assertions.assertEquals(LobbyFailureKind.REFUSED, failure.getKind());
        Assertions.assertEquals(identity, failure.findHostIdentity());
        Assertions.assertEquals(1, host.findRoom().getMembers().size());

        LobbyGuest<NetworkAddress> member = this.join(host, identity, this.hostMaps, "secret");

        this.pollUntil(() -> member.getLobbyState() == LobbyState.OPEN);

        LobbyGuest<NetworkAddress> full = this.join(host, identity, this.hostMaps, "secret");

        this.pollUntil(() -> full.getLobbyState() == LobbyState.REFUSED);

        Assertions.assertEquals(JoinRefusal.ROOM_FULL, full.findRefusal());

        member.request(RoomChange.ready(true));
        host.request(RoomChange.ready(true));
        this.pollUntil(host::isReadyToStart);
        host.start(LockstepGameScenario.SEED);
        this.pollUntil(() -> member.getLobbyState() == LobbyState.STARTED);

        LobbyGuest<NetworkAddress> late = this.join(host, identity, this.hostMaps, "secret");

        this.pollUntil(() -> late.getLobbyState() == LobbyState.REFUSED);

        Assertions.assertEquals(JoinRefusal.GAME_STARTED, late.findRefusal());
    }

    @Test
    void chat_lines_reach_every_member_and_a_kicked_guest_leaves_with_the_reason() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        LobbyHost<NetworkAddress> host = this.host(identity, this.createDuelSlots(), 3, "");
        LobbyGuest<NetworkAddress> first = this.join(host, identity, this.hostMaps, "");
        LobbyGuest<NetworkAddress> second = this.join(host, identity, this.hostMaps, "");

        this.pollUntil(() -> host.findRoom().getMembers().size() == 3 && second.findLocalMember() != null && first.findLocalMember() != null);

        first.sendChat("good luck");
        host.sendChat("have fun");
        this.pollUntil(() -> second.getChat().size() == 2 && first.getChat().size() == 2);

        List<String> hostLines = host.getChat().stream().map(RoomChatLine::getText).toList();

        Assertions.assertEquals(List.of("have fun", "good luck"), hostLines, "the host's line first, the guest's when it arrived");
        Assertions.assertEquals(hostLines, second.getChat().stream().map(RoomChatLine::getText).toList(), "every member in the host's order");
        Assertions.assertEquals(List.of("host", "guest 1"), first.getChat().stream().map(RoomChatLine::getName).toList());

        LockstepPeer kicked = host.findRoom().getMembers().get(1).getPeer();

        Assertions.assertTrue(host.kick(kicked));

        this.pollUntil(() -> first.getLobbyState() == LobbyState.CLOSED && second.findRoom().getMembers().size() == 2);

        Assertions.assertEquals(LobbyFailureKind.KICKED, Objects.requireNonNull(first.findFailure()).getKind());
        Assertions.assertEquals(SlotState.OPEN, Objects.requireNonNull(host.findRoom().findSlot(SECOND_SLOT)).getState(),
                                "the kicked guest's slot opens");
        Assertions.assertFalse(host.kick(kicked));
    }

    @Test
    void a_guest_that_cannot_reach_an_earlier_guest_leaves_and_the_host_does_not_start_before() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        LobbyHost<NetworkAddress> host = this.host(identity, this.createDuelSlots(), 3, "");
        LobbyGuest<NetworkAddress> first = this.join(host, identity, this.hostMaps, "");

        this.pollUntil(() -> first.findLocalMember() != null);

        BlockingNetwork blocking = new BlockingNetwork(new LanNetwork(this.memory.open()));
        LobbyGuest<NetworkAddress> second = new LobbyGuest<>(blocking, RoomJoin.direct(host.getNetwork().getLocalAddress(), ""),
                                                             this.clock, identity, this.codec, this.hostMaps, "blocked");

        this.networks.add(blocking);
        this.lobbies.add(second);
        blocking.blocked.add(first.getNetwork().getLocalAddress());

        for (GameLobby<NetworkAddress> lobby : List.of(host, first)) {
            lobby.request(RoomChange.ready(true));
        }

        this.pollUntil(() -> second.findLocalMember() != null || second.getLobbyState() == LobbyState.CLOSED);

        Assertions.assertFalse(host.isReadyToStart(), "the host waits for the later guest");

        this.pollUntil(() -> second.getLobbyState() == LobbyState.CLOSED);

        LobbyFailure failure = second.findFailure();

        Assertions.assertNotNull(failure, "the later guest of the pair leaves");
        Assertions.assertEquals(LobbyFailureKind.MEMBER_UNREACHABLE, failure.getKind());
        Assertions.assertEquals("guest 1", failure.findMemberName());
        Assertions.assertEquals(LobbyState.OPEN, first.getLobbyState());

        this.pollUntil(() -> host.findRoom().getMembers().size() == 2 && host.isReadyToStart());
    }

    @Test
    void get_round_trip_millis_should_take_the_network_measurement_before_the_lobby_connection() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        LobbyHost<NetworkAddress> host = this.host(identity, this.createDuelSlots(), 3, "");
        LobbyGuest<NetworkAddress> first = this.join(host, identity, this.hostMaps, "");

        this.pollUntil(() -> first.findLocalMember() != null);

        BlockingNetwork measuring = new BlockingNetwork(new LanNetwork(this.memory.open()));

        this.networks.add(measuring);
        measuring.latencyEstimate = MEASURED_LATENCY;

        LobbyGuest<NetworkAddress> second = this.join(measuring, host, identity, this.hostMaps, "");

        this.pollUntil(() -> first.findRoom() != null && first.findRoom().getMembers().size() == 3 &&
                             second.findRoom() != null && second.findRoom().getMembers().size() == 3);

        List<RoomMember> hostMembers = host.findRoom().getMembers();
        List<RoomMember> firstMembers = Objects.requireNonNull(first.findRoom()).getMembers();
        List<RoomMember> secondMembers = Objects.requireNonNull(second.findRoom()).getMembers();

        this.pollUntil(() -> host.getLatencyEstimate(hostMembers.get(1).getPeer()).isKnown() &&
                             first.getLatencyEstimate(firstMembers.get(0).getPeer()).isKnown());

        Assertions.assertEquals(LatencyEstimate.UNKNOWN, host.getLatencyEstimate(hostMembers.get(0).getPeer()), "the own member");
        Assertions.assertTrue(host.getLatencyEstimate(hostMembers.get(1).getPeer()).isKnown(), "the lobby connection measures the guest");
        Assertions.assertEquals(LatencyEstimate.UNKNOWN, first.getLatencyEstimate(firstMembers.get(2).getPeer()),
                                "a network of plain sockets measures no other guest");
        Assertions.assertEquals(MEASURED_LATENCY, second.getLatencyEstimate(secondMembers.get(0).getPeer()), "the measured host");
        Assertions.assertEquals(MEASURED_LATENCY, second.getLatencyEstimate(secondMembers.get(1).getPeer()), "the measured guest");
        Assertions.assertEquals(LatencyEstimate.UNKNOWN, second.getLatencyEstimate(secondMembers.get(2).getPeer()), "the own member");
    }

    @Test
    void a_guest_whose_host_does_not_answer_closes_its_lobby_and_later_polls_do_nothing() throws IOException {
        NetworkAddress unused = new LanNetwork(this.memory.open()).getLocalAddress();
        LobbyGuest<NetworkAddress> guest = new LobbyGuest<>(this.open(), RoomJoin.direct(unused, ""),
                                                            this.clock, createIdentity("1.0.0", 1), this.codec, this.hostMaps, "guest");

        this.lobbies.add(guest);

        guest.poll();
        this.clock.advance(ReliableStream.TIMEOUT_MILLIS);
        guest.poll();
        guest.poll();

        LobbyFailure failure = guest.findFailure();

        Assertions.assertEquals(LobbyState.CLOSED, guest.getLobbyState());
        Assertions.assertNotNull(failure);
        Assertions.assertEquals(LobbyFailureKind.HOST_UNREACHABLE, failure.getKind());
        Assertions.assertThrows(IllegalStateException.class, () -> guest.request(RoomChange.ready(true)));
    }

    @Test
    void a_room_with_more_slots_than_a_room_message_counts_does_not_open() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        List<RoomSlot> slots = new ArrayList<>();

        for (int index = 0; index < LobbyCodec.MAXIMUM_SLOT_COUNT; index++) {
            slots.add(RoomSlot.open(index, Team.of(0), index));
        }

        LobbyHost<NetworkAddress> host = this.host(identity, slots, 2, "");
        LobbyGuest<NetworkAddress> guest = this.join(host, identity, this.hostMaps, "");

        this.pollUntil(() -> guest.findRoom() != null && guest.findRoom().getMembers().size() == 2);

        Assertions.assertEquals(LobbyCodec.MAXIMUM_SLOT_COUNT, Objects.requireNonNull(guest.findRoom()).getSlots().size(),
                                "the guest reads every slot of the largest room");

        slots.add(RoomSlot.open(LobbyCodec.MAXIMUM_SLOT_COUNT, Team.of(0), LobbyCodec.MAXIMUM_SLOT_COUNT));

        Assertions.assertThrows(IllegalArgumentException.class, () -> this.host(identity, slots, 2, ""));
    }

    @Test
    void guest_greets_without_the_password_a_network_checked_already() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        LobbyHost<NetworkAddress> host = this.host(identity, this.createDuelSlots(), 3, "secret");

        host.publish(new LimitedDirectory(description -> true, true), "Duel");

        LobbyGuest<NetworkAddress> guest = this.join(host, identity, this.hostMaps, "");

        this.pollUntil(() -> guest.getLobbyState() == LobbyState.OPEN);

        Assertions.assertEquals(2, host.findRoom().getMembers().size(), "the host does not check the password again");
    }

    @Test
    void publish_should_leave_the_room_unpublished_when_the_directory_refuses_it() throws IOException {
        LobbyHost<NetworkAddress> host = this.host(createIdentity("1.0.0", 1), this.createDuelSlots(), 3, "");
        LimitedDirectory refusing = new LimitedDirectory(description -> false);
        LimitedDirectory taking = new LimitedDirectory(description -> true);

        Assertions.assertThrows(IllegalArgumentException.class, () -> host.publish(refusing, "Duel"));
        Assertions.assertNull(host.findPublishedRoom());

        host.poll();

        PublishedRoom published = host.publish(taking, "Duel");

        Assertions.assertSame(published, host.findPublishedRoom(), "another directory publishes the room");
        Assertions.assertEquals("Duel", published.getDescription().getRoomName());

        host.close();

        Assertions.assertTrue(taking.closed, "the host closes the directory that publishes its room");
        Assertions.assertFalse(refusing.closed, "the directory that refused the room stays the caller's");
    }

    @Test
    void changes_the_room_listing_does_not_take_are_refused_and_a_join_keeps_the_last_description() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        MapReference plains = this.hostMaps.add("Plains", new byte[]{1});
        MapReference longNamed = this.hostMaps.add("x".repeat(LISTED_NAME_LENGTH + 1), new byte[]{2});
        LobbyHost<NetworkAddress> host = this.host(identity, this.createDuelSlots(), 3, "");
        LimitedDirectory directory = new LimitedDirectory(description -> description.getMapName().length() <= LISTED_NAME_LENGTH &&
                                                                         description.getMemberCount() == 1);
        PublishedRoom published = host.publish(directory, "Duel");

        Assertions.assertTrue(host.request(RoomChange.map(plains)));
        Assertions.assertEquals("Plains", published.getDescription().getMapName(), "the listing takes a change that fits at once");
        Assertions.assertFalse(host.request(RoomChange.map(longNamed)), "the listing does not take the map's name");
        Assertions.assertTrue(host.findRoom().getMap().isSameMap(plains));

        LobbyGuest<NetworkAddress> guest = this.join(host, identity, this.hostMaps, "");

        this.pollUntil(() -> guest.findRoom() != null && guest.findRoom().getMembers().size() == 2);

        Assertions.assertEquals(1, published.getDescription().getMemberCount(), "the listing keeps the last description it took");
        Assertions.assertEquals("Plains", published.getDescription().getMapName());
        Assertions.assertEquals(LobbyState.OPEN, guest.getLobbyState());
        Assertions.assertTrue(host.request(RoomChange.ready(true)), "a change that keeps the room's description applies");

        guest.request(RoomChange.ready(true));
        this.pollUntil(host::isReadyToStart);
    }

    @Test
    void a_published_room_lists_the_map_name_its_rules_give() throws IOException {
        MapReference plains = this.hostMaps.add("plains.map", new byte[]{1});
        MapReference ford = this.hostMaps.add("ford.map", new byte[]{2});
        MapReference marsh = this.hostMaps.add("marsh.map", new byte[]{3});
        TitledRules rules = new TitledRules(Map.of(this.twinRocks.getName(), "Dawn Rocks", plains.getName(), "Open Plains",
                                                   marsh.getName(), "x".repeat(LISTED_NAME_LENGTH + 1)));
        LobbyHost<NetworkAddress> host = this.host(createIdentity("1.0.0", 1), this.createDuelSlots(), 3, "", rules);
        PublishedRoom published = host.publish(new LimitedDirectory(description -> description.getMapName().length() <= LISTED_NAME_LENGTH), "Duel");

        Assertions.assertEquals("Dawn Rocks", published.getDescription().getMapName(), "the listing shows the map name of the rules");
        Assertions.assertTrue(host.request(RoomChange.map(plains)));
        Assertions.assertEquals("Open Plains", published.getDescription().getMapName(), "the listed name follows the room's map");
        Assertions.assertFalse(host.request(RoomChange.map(marsh)), "the listing does not take the map name of the rules");
        Assertions.assertTrue(host.request(RoomChange.map(ford)));
        Assertions.assertEquals("ford.map", published.getDescription().getMapName(), "a map the rules do not name is listed by its reference");
    }

    @Test
    void the_host_swaps_slots_and_applies_the_changes_its_rules_resolve() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        Faction raiders = this.scenario.getScenario().getRaiders();
        List<RoomSlot> slots = List.of(RoomSlot.open(FIRST_SLOT, Team.of(0), FIRST_SLOT), RoomSlot.open(SECOND_SLOT, Team.of(0), SECOND_SLOT),
                                       RoomSlot.open(THIRD_SLOT, Team.of(1), THIRD_SLOT));
        LobbyHost<NetworkAddress> host = this.host(identity, slots, 2, "", new TeamPickingRules());
        LobbyGuest<NetworkAddress> guest = this.join(host, identity, this.hostMaps, "");

        this.pollUntil(() -> findMember(guest, 1) != null);

        Assertions.assertEquals(1, findMemberNumber(host, SECOND_SLOT), "the guest takes the first open slot");

        guest.request(RoomChange.team(requireSlot(guest, SECOND_SLOT), Team.of(1)));
        this.pollUntil(() -> findMemberNumber(guest, THIRD_SLOT) == 1);

        Assertions.assertEquals(SlotState.OPEN, requireSlot(host, SECOND_SLOT).getState(), "the rules move the guest to the open slot of the team");
        Assertions.assertEquals(Team.of(0), requireSlot(host, SECOND_SLOT).getTeam());
        Assertions.assertFalse(host.request(RoomChange.observe()), "the rules resolve the request into no change");
        Assertions.assertTrue(host.request(RoomChange.faction(requireSlot(host, FIRST_SLOT), raiders)));

        guest.request(RoomChange.swapSlots(requireSlot(guest, FIRST_SLOT), requireSlot(guest, THIRD_SLOT)));
        guest.request(RoomChange.ready(true));
        this.pollUntil(() -> Objects.requireNonNull(findMember(host, 1)).isReady());

        Assertions.assertEquals(1, findMemberNumber(host, THIRD_SLOT), "a guest does not swap slots");
        Assertions.assertTrue(host.request(RoomChange.swapSlots(requireSlot(host, FIRST_SLOT), requireSlot(host, THIRD_SLOT))));

        this.pollUntil(() -> findMemberNumber(guest, FIRST_SLOT) == 1 && findMemberNumber(guest, THIRD_SLOT) == LobbyHost.HOST_PEER_NUMBER);

        Assertions.assertEquals(Team.of(0), requireSlot(guest, FIRST_SLOT).getTeam(), "each slot keeps its team");
        Assertions.assertEquals(Team.of(1), requireSlot(guest, THIRD_SLOT).getTeam());
        Assertions.assertEquals(THIRD_SLOT, requireSlot(guest, THIRD_SLOT).getColorIndex(), "each slot keeps its color");
        Assertions.assertSame(raiders, requireSlot(guest, FIRST_SLOT).findFaction(), "each slot keeps its faction");
        Assertions.assertFalse(Objects.requireNonNull(findMember(guest, 1)).isReady(), "a moved member is not ready");
        Assertions.assertFalse(host.request(RoomChange.swapSlots(requireSlot(host, FIRST_SLOT), requireSlot(host, FIRST_SLOT))),
                               "a slot does not swap with itself");
        Assertions.assertTrue(host.request(RoomChange.swapSlots(requireSlot(host, FIRST_SLOT), requireSlot(host, SECOND_SLOT))));

        this.pollUntil(() -> findMemberNumber(guest, SECOND_SLOT) == 1);

        Assertions.assertEquals(SlotState.OPEN, requireSlot(guest, FIRST_SLOT).getState(), "a swap with an open slot moves the member");
    }

    @Test
    void a_team_change_carries_no_team_on_the_wire_and_refuses_a_team_the_wire_does_not_carry() throws IOException {
        LobbyCodec<NetworkAddress> lobbyCodec = new LobbyCodec<>(this.codec, this.open().getAddressCodec());
        RoomSlot slot = RoomSlot.open(FIRST_SLOT, Team.of(0), FIRST_SLOT);

        for (Team team : List.of(Team.NONE, Team.of(0), Team.of(RoomSlot.MAXIMUM_VALUE))) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();

            lobbyCodec.writeChange(RoomChange.team(slot, team), new DataOutputStream(bytes));

            RoomChange read = lobbyCodec.readChange(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));

            Assertions.assertEquals(team, Assertions.assertInstanceOf(RoomChange.SetTeam.class, read).getTeam());
        }

        Assertions.assertThrows(IllegalArgumentException.class, () -> RoomChange.team(slot, Team.of(RoomSlot.MAXIMUM_VALUE + 1)));
    }

    @Test
    void every_member_sees_the_map_progress_of_a_guest_that_receives_the_map() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        byte[] largeContents = new byte[LARGE_MAP_LENGTH];

        new SplittableRandom(LockstepGameScenario.SEED).nextBytes(largeContents);

        MapReference large = this.hostMaps.add("large plains", largeContents);
        LobbyHost<NetworkAddress> host = this.host(identity, this.createDuelSlots(), 3, "");
        LobbyGuest<NetworkAddress> receiver = this.join(host, identity, new MemoryMaps(), "");
        LobbyGuest<NetworkAddress> watcher = this.join(host, identity, this.hostMaps, "");
        List<Integer> seen = new ArrayList<>();

        this.pollUntil(() -> this.findMapState(host, 1) == LobbyMapState.PRESENT && this.findMapState(host, 2) == LobbyMapState.PRESENT);

        Assertions.assertEquals(RoomMember.COMPLETE_MAP_PROGRESS, Objects.requireNonNull(findMember(host, 1)).getMapProgress());
        Assertions.assertTrue(host.request(RoomChange.map(large)));

        this.pollUntil(() -> {
            RoomState room = watcher.findRoom();
            RoomMember seenReceiver = findMember(watcher, 1);

            if (room == null || seenReceiver == null || !room.getMap().isSameMap(large)) {
                return false;
            }

            if (seen.isEmpty() || seen.getLast() != seenReceiver.getMapProgress()) {
                seen.add(seenReceiver.getMapProgress());
            }

            return seenReceiver.getMapState() == LobbyMapState.PRESENT;
        });

        List<Integer> sorted = new ArrayList<>(seen);

        sorted.sort(null);

        Assertions.assertEquals(sorted, seen, "the progress only grows");
        Assertions.assertEquals(RoomMember.COMPLETE_MAP_PROGRESS, seen.getLast());
        Assertions.assertTrue(seen.stream().anyMatch(progress -> progress > 0 && progress < RoomMember.COMPLETE_MAP_PROGRESS),
                              "a member sees the progress of a running transfer: " + seen);
        Assertions.assertEquals(RoomMember.COMPLETE_MAP_PROGRESS, Objects.requireNonNull(receiver.findLocalMember()).getMapProgress());
    }

    @Test
    void a_guest_joining_again_keeps_its_new_connection_when_the_close_of_its_old_one_arrives_late() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        byte[] largeContents = new byte[LARGE_MAP_LENGTH];

        new SplittableRandom(LockstepGameScenario.SEED).nextBytes(largeContents);

        MapReference large = this.hostMaps.add("large plains", largeContents);
        Set<Set<NetworkAddress>> connections = new HashSet<>();
        ConnectedNetwork guestNetwork = this.openConnected(connections);
        LobbyHost<NetworkAddress> host = this.host(this.openConnected(connections), identity, this.createDuelSlots(), 3, "", new ScenarioRules());

        Assertions.assertTrue(host.request(RoomChange.map(large)));

        LobbyGuest<NetworkAddress> leaving = this.join(guestNetwork, host, identity, new MemoryMaps(), "");

        this.pollUntil(() -> leaving.getMapExchange().getProgress() > 0);

        // The guest leaves during its download and joins again before the host polls: the old connection's close arrives over the new one.
        leaving.close();

        MemoryMaps maps = new MemoryMaps();
        LobbyGuest<NetworkAddress> again = this.join(guestNetwork, host, identity, maps, "");

        this.pollUntil(() -> {
            Assertions.assertNull(again.findFailure(), "the guest that joined again stays in the room");

            return this.findMapState(host, 2) == LobbyMapState.PRESENT;
        });

        Assertions.assertEquals(2, host.findRoom().getMembers().size(), "the host and the guest that joined again");
        Assertions.assertArrayEquals(largeContents, maps.findContents(large));
        Assertions.assertEquals(LobbyState.OPEN, again.getLobbyState());
    }

    @Test
    void a_guest_joining_again_is_welcomed_when_the_close_of_its_old_connection_is_lost() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        Set<Set<NetworkAddress>> connections = new HashSet<>();
        ConnectedNetwork guestNetwork = this.openConnected(connections);
        LobbyHost<NetworkAddress> host = this.host(this.openConnected(connections), identity, this.createDuelSlots(), 3, "", new ScenarioRules());
        LobbyGuest<NetworkAddress> leaving = this.join(guestNetwork, host, identity, this.hostMaps, "");

        this.pollUntil(() -> leaving.findLocalMember() != null);

        int leavingNumber = Objects.requireNonNull(leaving.findLocalMember()).getPeer().getNumber();

        // The guest leaves and joins again before the host polls: the host hears neither the close nor the disconnect of the old connection.
        guestNetwork.setStreamClosesLost(true);
        leaving.close();
        guestNetwork.setStreamClosesLost(false);

        LobbyGuest<NetworkAddress> again = this.join(guestNetwork, host, identity, this.hostMaps, "");

        this.pollUntil(() -> again.findLocalMember() != null && host.findRoom().getMembers().size() == 2);

        Assertions.assertEquals(LobbyState.OPEN, again.getLobbyState());
        Assertions.assertNull(findMember(host, leavingNumber), "the old connection's member left the room");
    }

    @Test
    void a_guest_joining_again_keeps_its_place_when_an_earlier_member_disconnects_it_from_an_older_room() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        Set<Set<NetworkAddress>> connections = new HashSet<>();
        ConnectedNetwork memberNetwork = this.openConnected(connections);
        ConnectedNetwork guestNetwork = this.openConnected(connections);
        LobbyHost<NetworkAddress> host = this.host(this.openConnected(connections), identity, this.createDuelSlots(), 3, "", new ScenarioRules());
        NetworkAddress hostAddress = host.getNetwork().getLocalAddress();
        LobbyGuest<NetworkAddress> member = this.join(memberNetwork, host, identity, this.hostMaps, "");

        this.pollUntil(() -> member.findLocalMember() != null);

        LobbyGuest<NetworkAddress> leaving = this.join(guestNetwork, host, identity, this.hostMaps, "");

        this.pollUntil(() -> leaving.findLocalMember() != null && findMember(member, 2) != null &&
                             memberNetwork.isConnected(guestNetwork.getLocalAddress()));

        // The earlier member hears nothing of the host while the guest leaves and joins again.
        memberNetwork.hold(hostAddress);
        leaving.close();

        LobbyGuest<NetworkAddress> again = this.join(guestNetwork, host, identity, this.hostMaps, "");

        this.pollUntil(() -> again.findLocalMember() != null && guestNetwork.isConnected(memberNetwork.getLocalAddress()));

        // The earlier member takes the held rooms one datagram per round: the room without the guest disconnects its address, a later room
        // connects it again.
        for (int round = 0; round < ROUND_LIMIT && memberNetwork.releaseHeld(); round++) {
            this.pollRound();

            Assertions.assertNull(again.findFailure(), "the guest that joined again stays in the room");
        }

        memberNetwork.releaseAll();

        Assertions.assertTrue(memberNetwork.disconnected.contains(guestNetwork.getLocalAddress()), "the older room disconnects the guest's address");

        for (GameLobby<NetworkAddress> lobby : List.of(member, again, host)) {
            lobby.request(RoomChange.ready(true));
        }

        this.pollUntil(host::isReadyToStart);

        Assertions.assertEquals(LobbyState.OPEN, again.getLobbyState());
        Assertions.assertEquals(3, host.findRoom().getMembers().size());
    }

    @Test
    void a_guest_leaves_when_the_announced_room_no_longer_lists_it() throws IOException {
        LanNetwork hostNetwork = this.open();
        LobbyCodec<NetworkAddress> lobbyCodec = new LobbyCodec<>(this.codec, hostNetwork.getAddressCodec());
        LockstepPeer guestPeer = new LockstepPeer(LobbyHost.HOST_PEER_NUMBER + 1);
        RoomState hostOnly = this.createRoom(this.createDuelSlots(), 2)
                                 .withJoined(new RoomMember(new LockstepPeer(LobbyHost.HOST_PEER_NUMBER), "host", false, LobbyMapState.PRESENT));
        LobbyGuest<NetworkAddress> guest = new LobbyGuest<>(this.open(), RoomJoin.direct(hostNetwork.getLocalAddress(), ""),
                                                            this.clock, createIdentity("1.0.0", 1), this.codec, this.hostMaps, "guest");

        this.lobbies.add(guest);

        // A room host that speaks the wire format directly welcomes the guest, announces the room with it, then without it.
        try (ReliablePort<NetworkAddress> port = new ReliablePort<>(hostNetwork.openPort(GameNetwork.LOBBY_PORT), this.clock, true)) {
            List<ReliableStream<NetworkAddress>> accepted = new ArrayList<>();

            this.pollUntil(() -> {
                port.poll();

                ReliableStream<NetworkAddress> stream = port.accept();

                if (stream != null) {
                    accepted.add(stream);
                }

                return !accepted.isEmpty();
            });

            LobbyConnection<NetworkAddress> connection = new LobbyConnection<>(accepted.getFirst());

            connection.send(lobbyCodec.createMessage(LobbyCodec.MessageType.WELCOME, output -> output.writeShort(guestPeer.getNumber())));
            connection.send(lobbyCodec.createMessage(LobbyCodec.MessageType.ROOM,
                                                     output -> lobbyCodec.writeRoom(hostOnly.withJoined(new RoomMember(guestPeer, "guest")), output)));
            this.pollUntil(() -> {
                port.poll();

                return guest.findLocalMember() != null;
            });

            Assertions.assertEquals(LobbyState.OPEN, guest.getLobbyState());

            connection.send(lobbyCodec.createMessage(LobbyCodec.MessageType.ROOM, output -> lobbyCodec.writeRoom(hostOnly, output)));
            this.pollUntil(() -> {
                port.poll();

                return guest.getLobbyState() != LobbyState.OPEN;
            });
        }

        LobbyFailure failure = guest.findFailure();

        Assertions.assertEquals(LobbyState.CLOSED, guest.getLobbyState());
        Assertions.assertNotNull(failure);
        Assertions.assertEquals(LobbyFailureKind.CONNECTION_LOST, failure.getKind());
        Assertions.assertNull(guest.findLocalMember(), "the guest holds no slot of the announced room");
    }

    @Test
    void listeners_hear_the_members_chat_lines_states_and_start_of_their_lobby() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        LobbyHost<NetworkAddress> host = this.host(identity, this.createDuelSlots(), 3, "");
        EventListener hostEvents = new EventListener();
        EventListener guestEvents = new EventListener();
        EventListener leavingEvents = new EventListener();
        EventListener removed = new EventListener();
        List<LobbyState> startedStates = new ArrayList<>();

        host.addListener(hostEvents);
        host.addListener(removed);
        host.removeListener(removed);

        LobbyGuest<NetworkAddress> guest = this.join(host, identity, this.hostMaps, "");

        guest.addListener(guestEvents);
        this.pollUntil(() -> guest.findRoom() != null && guest.findRoom().getMembers().size() == 2);

        for (GameLobby<NetworkAddress> lobby : List.of(host, guest)) {
            lobby.addListener(new LobbyListener<>() {
                @Override
                public void onStarted(@NotNull NetworkGameStart<NetworkAddress> start) {
                    startedStates.add(lobby.getLobbyState());
                }
            });
        }

        LobbyGuest<NetworkAddress> leaving = this.join(host, identity, this.hostMaps, "");

        leaving.addListener(leavingEvents);
        this.pollUntil(() -> guest.findRoom().getMembers().size() == 3 && leaving.getLobbyState() == LobbyState.OPEN);
        leaving.close();
        this.pollUntil(() -> guest.findRoom().getMembers().size() == 2);

        guest.sendChat("good luck");
        this.pollUntil(() -> guest.getChat().size() == 1);
        guest.request(RoomChange.ready(true));
        host.request(RoomChange.ready(true));
        this.pollUntil(host::isReadyToStart);
        host.start(LockstepGameScenario.SEED);
        this.pollUntil(() -> guest.getLobbyState() == LobbyState.STARTED);

        Assertions.assertEquals(List.of("joined guest 1", "joined guest 2", "left guest 2", "chat good luck", "started", "OPEN STARTED"),
                                hostEvents.events);
        Assertions.assertEquals(List.of("JOINING OPEN", "joined guest 2", "left guest 2", "chat good luck", "started", "OPEN STARTED"),
                                guestEvents.events, "a guest hears the members that join after it");
        Assertions.assertEquals(List.of(LobbyState.STARTED, LobbyState.STARTED), startedStates, "the lobby is started when its listeners hear it");
        Assertions.assertEquals("OPEN CLOSED", leavingEvents.events.getLast(), "a guest that closes its lobby hears the closed state");
        Assertions.assertNull(guestEvents.firstPrevious, "a guest's first room has no room before it");
        Assertions.assertTrue(hostEvents.roomCount > 0);
        Assertions.assertEquals(List.of(), removed.events, "a removed listener hears nothing");
    }

    @Test
    void the_rules_resolve_joins_and_leaves_into_the_room_the_host_keeps() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        LobbyHost<NetworkAddress> host = this.host(identity, this.createDuelSlots(), 3, "", new SeatingRules());
        LobbyGuest<NetworkAddress> guest = this.join(host, identity, this.hostMaps, "");

        this.pollUntil(() -> guest.getLobbyState() == LobbyState.OPEN);

        LobbyGuest<NetworkAddress> refused = this.join(host, identity, this.hostMaps, "");

        this.pollUntil(() -> refused.getLobbyState() == LobbyState.REFUSED);

        Assertions.assertEquals(JoinRefusal.ROOM_FULL, refused.findRefusal(), "a join the rules refuse is refused as a full room");
        Assertions.assertEquals(2, host.findRoom().getMembers().size());
        Assertions.assertThrows(IllegalArgumentException.class, () -> guest.request(RoomChange.join()), "only the host makes a join");
        Assertions.assertThrows(IllegalArgumentException.class, () -> host.request(RoomChange.leave()), "only the host makes a leave");

        guest.close();
        this.pollUntil(() -> host.findRoom().getMembers().size() == 1);

        Assertions.assertEquals(SlotState.COMPUTER, requireSlot(host, SECOND_SLOT).getState(), "the rules give the left member's slot to a computer");
    }

    @Test
    void the_host_joins_the_slot_that_the_rules_resolve() throws IOException {
        RoomRules rules = new StandardRoomRules() {
            @Override
            public @NotNull RoomState resolve(@NotNull RoomState room, @NotNull RoomMember member, @NotNull RoomChange change) {
                RoomState changed = change.apply(room, member);

                return change instanceof RoomChange.Join
                       ? RoomChange.takeSlot(Objects.requireNonNull(changed.findSlot(SECOND_SLOT))).apply(changed, member)
                       : changed;
            }
        };
        LobbyHost<NetworkAddress> host = this.host(createIdentity("1.0.0", 1), this.createDuelSlots(), 3, "", rules);

        Assertions.assertSame(host.findLocalMember().getPeer(), requireSlot(host, SECOND_SLOT).findMember());
        Assertions.assertEquals(SlotState.OPEN, requireSlot(host, FIRST_SLOT).getState());
    }

    @Test
    void a_room_whose_rules_refuse_the_host_is_not_opened() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        GameNetwork<NetworkAddress> network = this.open();
        RoomRules refusing = new StandardRoomRules() {
            @Override
            public boolean allows(@NotNull RoomState room, @NotNull RoomMember member, @NotNull RoomChange change) {
                return false;
            }
        };
        RoomRules unresolved = new StandardRoomRules() {
            @Override
            public @Nullable RoomState resolve(@NotNull RoomState room, @NotNull RoomMember member, @NotNull RoomChange change) {
                return null;
            }
        };

        Assertions.assertThrows(IllegalArgumentException.class, () -> this.host(network, identity, this.createDuelSlots(), 3, "", refusing));
        Assertions.assertThrows(IllegalArgumentException.class, () -> this.host(network, identity, this.createDuelSlots(), 3, "", unresolved));

        LobbyHost<NetworkAddress> host = this.host(network, identity, this.createDuelSlots(), 3, "", new StandardRoomRules());

        Assertions.assertEquals(1, host.findRoom().getMembers().size(), "the network stays free for another room");
    }

    @Test
    void slot_options_reach_every_member_and_a_start_takes_another_room() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        LobbyHost<NetworkAddress> host = this.host(identity, this.createDuelSlots(), 3, "");
        LobbyGuest<NetworkAddress> guest = this.join(host, identity, this.hostMaps, "");

        this.pollUntil(() -> guest.findRoom() != null && guest.findRoom().getMembers().size() == 2);

        Assertions.assertTrue(host.request(RoomChange.slotOption(requireSlot(host, FIRST_SLOT), GOLD, STARTING_GOLD)));
        Assertions.assertFalse(host.request(RoomChange.slotOption(requireSlot(host, SECOND_SLOT), GOLD, STARTING_GOLD)),
                               "the host does not change the slot of a guest");

        guest.request(RoomChange.slotOption(requireSlot(guest, SECOND_SLOT), GOLD, STARTING_GOLD + 1));
        this.pollUntil(() -> requireSlot(guest, SECOND_SLOT).getOption(GOLD) == STARTING_GOLD + 1);

        Assertions.assertEquals(STARTING_GOLD, requireSlot(guest, FIRST_SLOT).getOption(GOLD), "the room message carries the slot options");
        Assertions.assertEquals(GameOptions.DEFAULTS.get(GOLD), host.findRoom().getOptions().get(GOLD), "the room's own options stay");

        guest.request(RoomChange.ready(true));
        host.request(RoomChange.ready(true));
        this.pollUntil(host::isReadyToStart);

        NetworkGameStart<NetworkAddress> hostStart = host.start(LockstepGameScenario.SEED);

        this.pollUntil(() -> guest.getLobbyState() == LobbyState.STARTED);

        NetworkGameStart<NetworkAddress> started = Objects.requireNonNull(guest.findStart());
        RoomMember member = started.getRoom().getMembers().get(1);
        RoomMember renamed = new RoomMember(member.getPeer(), "renamed", member.isReady(), member.getMapState(), member.getMapProgress());
        NetworkGameStart<NetworkAddress> changed = started.withRoom(started.getRoom().withMember(renamed));
        Game game = this.scenario.createGame(changed.getSetup());

        Assertions.assertEquals("renamed", changed.createFileStart(game).getMembers().get(1).getName(), "the start takes the other room");
        Assertions.assertEquals(started.getSessionId(), changed.getSessionId());
        Assertions.assertSame(started.getLocalPeer(), changed.getLocalPeer());
        Assertions.assertEquals(started.getRoutes(), changed.getRoutes());
        Assertions.assertEquals(started.getStartMillis(), changed.getStartMillis());
        Assertions.assertTrue(started.isAuthenticatedByRoomKey(), "the game datagrams of a local network carry the room key tag");
        Assertions.assertTrue(changed.isAuthenticatedByRoomKey(), "the start with another room keeps the room key");

        DatagramLockstepTransport<NetworkAddress> hostTransport = hostStart.createTransport(host.getNetwork(), this.clock, TIMEOUTS);
        DatagramLockstepTransport<NetworkAddress> guestTransport = changed.createTransport(guest.getNetwork(), this.clock, TIMEOUTS);
        List<LockstepGameScenario.Machine> machines = List.of(this.createMachine(hostStart, hostTransport, NO_ORDER),
                                                              this.createMachine(changed, guestTransport, NO_ORDER));

        LockstepGameScenario.run(machines, FRAME_COUNT, () -> {
            this.clock.advance(ROUND_MILLIS);
            hostTransport.poll();
            guestTransport.poll();
        });

        Assertions.assertEquals(machines.get(0).getTickHashes(), machines.get(1).getTickHashes(), "the host takes the tagged turns of the guest");
    }

    @Test
    void the_room_on_the_map_it_is_on_keeps_the_map_answers_and_starts_again() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0", 1);
        LobbyHost<NetworkAddress> host = this.host(identity, this.createDuelSlots(), 2, "");
        LobbyGuest<NetworkAddress> guest = this.join(host, identity, this.hostMaps, "");

        this.pollUntil(() -> findMapState(host, 1) == LobbyMapState.PRESENT);
        guest.request(RoomChange.ready(true));
        host.request(RoomChange.ready(true));
        this.pollUntil(host::isReadyToStart);

        Assertions.assertTrue(host.request(RoomChange.map(host.findRoom().getMap())));
        Assertions.assertFalse(host.isReadyToStart(), "the map change clears the readiness");
        Assertions.assertEquals(LobbyMapState.PRESENT, host.findLocalMember().getMapState());
        Assertions.assertEquals(LobbyMapState.PRESENT, findMapState(host, 1), "the guest's answer for the same map stays");

        guest.request(RoomChange.ready(true));
        host.request(RoomChange.ready(true));
        this.pollUntil(host::isReadyToStart);
        host.start(LockstepGameScenario.SEED);
        this.pollUntil(() -> guest.getLobbyState() == LobbyState.STARTED);
    }

    private @NotNull List<@NotNull RoomSlot> createDuelSlots() {
        return List.of(RoomSlot.open(FIRST_SLOT, Team.NONE, FIRST_SLOT), RoomSlot.open(SECOND_SLOT, Team.NONE, SECOND_SLOT));
    }

    private @NotNull LockstepGameScenario.Machine createMachine(@NotNull NetworkGameStart<NetworkAddress> start,
                                                                @NotNull DatagramLockstepTransport<NetworkAddress> transport,
                                                                int orderTick) throws IOException {
        Simulation simulation = new Simulation(this.scenario.createGame(start.getSetup()));

        return this.scenario.createMachine(simulation.getGame(),
                                           events -> start.createSession(simulation, SessionInputsWrapper.NONE, transport,
                                                                         this.scenario.getCommands(), events),
                                           orderTick);
    }

    private @NotNull List<@NotNull Long> runInMemory() throws IOException {
        LockstepPeer first = new LockstepPeer(0);
        LockstepPeer second = new LockstepPeer(1);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(first, second));
        List<LockstepGameScenario.Machine> machines = List.of(
                this.scenario.createMachine(first, network.getTransport(first), LockstepGameScenario.SEED, PATROL_TICK),
                this.scenario.createMachine(second, network.getTransport(second), LockstepGameScenario.SEED, NO_ORDER)
        );

        LockstepGameScenario.run(machines, FRAME_COUNT, () -> {
        });

        return machines.getFirst().getTickHashes();
    }

    private @Nullable LobbyMapState findMapState(@NotNull LobbyHost<NetworkAddress> host, int peerNumber) {
        for (RoomMember member : host.findRoom().getMembers()) {
            if (member.getPeer().getNumber() == peerNumber) {
                return member.getMapState();
            }
        }

        return null;
    }

    private @NotNull LobbyHost<NetworkAddress> host(@NotNull SessionIdentity identity, @NotNull List<@NotNull RoomSlot> slots, int capacity,
                                                    @NotNull String password) throws IOException {
        return this.host(identity, slots, capacity, password, new ScenarioRules());
    }

    private @NotNull LobbyHost<NetworkAddress> host(@NotNull SessionIdentity identity, @NotNull List<@NotNull RoomSlot> slots, int capacity,
                                                    @NotNull String password, @NotNull RoomRules rules) throws IOException {
        return this.host(this.open(), identity, slots, capacity, password, rules);
    }

    private @NotNull LobbyHost<NetworkAddress> host(@NotNull GameNetwork<NetworkAddress> network, @NotNull SessionIdentity identity,
                                                    @NotNull List<@NotNull RoomSlot> slots, int capacity,
                                                    @NotNull String password, @NotNull RoomRules rules) throws IOException {
        LobbyHost<NetworkAddress> lobby = new LobbyHost<>(network, this.clock, identity, this.codec, this.hostMaps, rules,
                                                          this.createRoom(slots, capacity), "host", password);

        this.lobbies.add(lobby);

        return lobby;
    }

    private @NotNull RoomState createRoom(@NotNull List<@NotNull RoomSlot> slots, int capacity) {
        return RoomState.create(this.twinRocks, slots, capacity, GameOptions.DEFAULTS,
                                SessionRules.turnBased(new TurnSchedule(LockstepGameScenario.TICKS_PER_TURN, LockstepGameScenario.LATENCY_TURNS)));
    }

    private @NotNull LobbyGuest<NetworkAddress> join(@NotNull LobbyHost<NetworkAddress> host, @NotNull SessionIdentity identity,
                                                     @NotNull LobbyMaps maps, @NotNull String password) throws IOException {
        return this.join(this.open(), host, identity, maps, password);
    }

    private @NotNull LobbyGuest<NetworkAddress> join(@NotNull GameNetwork<NetworkAddress> network, @NotNull LobbyHost<NetworkAddress> host,
                                                     @NotNull SessionIdentity identity, @NotNull LobbyMaps maps,
                                                     @NotNull String password) throws IOException {
        LobbyGuest<NetworkAddress> lobby = new LobbyGuest<>(network, RoomJoin.direct(host.getNetwork().getLocalAddress(), password),
                                                            this.clock, identity, this.codec, maps, "guest " + this.lobbies.size());

        this.lobbies.add(lobby);

        return lobby;
    }

    private @NotNull LanNetwork open() throws IOException {
        LanNetwork network = new LanNetwork(this.memory.open());

        this.networks.add(network);

        return network;
    }

    private @NotNull ConnectedNetwork openConnected(@NotNull Set<@NotNull Set<@NotNull NetworkAddress>> connections) throws IOException {
        ConnectedNetwork network = new ConnectedNetwork(new LanNetwork(this.memory.open()), connections);

        this.networks.add(network);

        return network;
    }

    /**
     * Polls every lobby and advances the clock until the condition holds.
     */
    private void pollUntil(@NotNull Condition condition) throws IOException {
        for (int round = 0; round < ROUND_LIMIT && !condition.isMet(); round++) {
            this.pollRound();
        }

        if (!condition.isMet()) {
            throw Exceptions.newAssertionError("The lobbies did not answer in {0} rounds.", ROUND_LIMIT);
        }
    }

    /**
     * Polls every lobby once and advances the clock.
     */
    private void pollRound() throws IOException {
        for (GameLobby<NetworkAddress> lobby : this.lobbies) {
            lobby.poll();
        }

        this.clock.advance(ROUND_MILLIS);
    }
}
