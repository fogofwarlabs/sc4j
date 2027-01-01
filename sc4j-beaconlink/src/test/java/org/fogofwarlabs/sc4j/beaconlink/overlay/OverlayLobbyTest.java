package org.fogofwarlabs.sc4j.beaconlink.overlay;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.beaconlink.api.*;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.beaconlink.test.nat.NatType;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.GameOptions;
import org.fogofwarlabs.sc4j.engine.game.GameSetupCodec;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.game.Team;
import org.fogofwarlabs.sc4j.engine.lockstep.PeerTurn;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.net.transport.DatagramLockstepTransport;
import org.fogofwarlabs.sc4j.engine.net.transport.PeerRoute;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.fogofwarlabs.sc4j.net.transfer.ByteArrayTransferSource;
import org.fogofwarlabs.sc4j.net.transfer.TransferSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Tests the engine's room lobby over the Beacon.Link overlay on 127.0.0.1 behind emulated NATs: the host publishes its room in the
 * Beacon.Link room directory, which accepts the guests into the overlay, three members whose symmetric pair has no direct path hold
 * channels to each other through the host, a guest without the map receives it over the transfer port, the host starts only once the
 * members are ready and connected, every member's start names the same session and participants, and the lockstep transports of the start
 * carry the same turns in the same order at every member, also when two members are connections of one account; a join the host refuses
 * ends with its reason, a join of a pair that cannot connect ends with the failure, and the host's room admission keeps its member cap: a
 * guest past it finds its channel closed with the refusal.
 */
final class OverlayLobbyTest {
    private static final @NotNull SessionIdentity IDENTITY = ClientScenario.createIdentity("1.0.0");
    private static final @NotNull SessionIdentity NEWER_IDENTITY = ClientScenario.createIdentity("1.0.1");

    private static final long CHANNEL_STEP_MILLIS = 100L;
    private static final long CONNECT_MILLIS = 30_000L;
    private static final long GAME_MILLIS = 60_000L;

    private static final int MAP_LENGTH = 50_000;
    private static final int MAXIMUM_MAP_LENGTH = 1 << 20;
    private static final int TURN_COUNT = 40;
    private static final int TURN_LENGTH = 1500;
    private static final int TURNS_IN_TRANSIT = 2;

    private static final int ROOM_CAPACITY = 3;
    private static final int FIRST_SLOT = 0;
    private static final int SECOND_SLOT = 1;

    private static final long SEED = 20261108L;
    private static final int FRAMES_PER_TURN = 2;
    private static final int LATENCY_TURNS = 2;

    /**
     * Holds the maps of one machine in memory.
     */
    private static final class MemoryMaps implements LobbyMaps {
        private final @NotNull List<@NotNull MapReference> references;
        private final @NotNull List<byte @NotNull []> contents;

        private MemoryMaps() {
            this.references = new ArrayList<>();
            this.contents   = new ArrayList<>();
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
        }
    }

    /**
     * Holds one member's transport of the started game, its next turn and the turns it received in order.
     */
    private static final class Machine {
        private final @NotNull DatagramLockstepTransport<LinkParticipant> transport;
        private final int peerNumber;

        private final @NotNull List<@NotNull String> received;
        private int sent;

        private Machine(@NotNull DatagramLockstepTransport<LinkParticipant> transport, int peerNumber) {
            this.transport  = transport;
            this.peerNumber = peerNumber;

            this.received = new ArrayList<>();
            this.sent     = 0;
        }

        private void step() {
            this.transport.poll();

            while (this.sent < TURN_COUNT && this.transport.getTurnsInTransit() < TURNS_IN_TRANSIT) {
                this.transport.sendTurn(createTurn(this.peerNumber, this.sent));
                this.sent++;
            }

            List<PeerTurn> turns = this.transport.receiveTurns();

            while (turns != null) {
                for (PeerTurn turn : turns) {
                    this.received.add(turn.getPeer().getNumber() + ":" + Arrays.hashCode(turn.getTurn()));
                }

                turns = this.transport.receiveTurns();
            }
        }
    }

    private static byte @NotNull [] createTurn(int peerNumber, int index) {
        byte[] turn = new byte[TURN_LENGTH];

        for (int position = 0; position < turn.length; position++) {
            turn[position] = (byte) (peerNumber * 31 + index * 7 + position);
        }

        return turn;
    }

    private static @NotNull NetworkGameStart<LinkParticipant> requireStart(@NotNull GameLobby<LinkParticipant> lobby) {
        NetworkGameStart<LinkParticipant> start = lobby.findStart();

        Assertions.assertNotNull(start, "the member's lobby started");

        return start;
    }


    private final @NotNull ClientScenario scenario;
    private final @NotNull NetworkClock clock;

    private final @NotNull GameSetupCodec codec;
    private final @NotNull MemoryMaps hostMaps;
    private final @NotNull MapReference map;

    private final @NotNull List<@NotNull GameLobby<LinkParticipant>> lobbies;
    private final @NotNull List<@NotNull LinkRoomJoin> joins;

    OverlayLobbyTest() {
        byte[] mapContents = new byte[MAP_LENGTH];

        new SplittableRandom(SEED).nextBytes(mapContents);

        this.scenario = new ClientScenario();
        this.clock    = this.scenario.getClock()::getEpochMillis;

        this.codec    = new GameSetupCodec(List.of(new Faction(ContentId.of("test", "north")), new Faction(ContentId.of("test", "south"))),
                                           List.of());
        this.hostMaps = new MemoryMaps();
        this.map      = MapReference.create("Ford", mapContents);

        this.lobbies = new ArrayList<>();
        this.joins   = new ArrayList<>();

        this.hostMaps.addMap(this.map, mapContents);
    }

    @AfterEach
    void closeScenario() {
        for (GameLobby<LinkParticipant> lobby : this.lobbies) {
            lobby.close();
        }

        this.scenario.close();
    }

    private @NotNull BeaconLinkClient openClient(@NotNull PeerSocket node, @NotNull NatType type, @NotNull SessionIdentity identity) throws IOException {
        BeaconLinkClient client = this.scenario.openClient(ParticipantIdentity.of(identity), List.of(ClientScenario.listed(node)),
                                                           this.scenario.openNat(type).openEndpoint());

        this.scenario.await(() -> client.findObservedAddress() != null, "the client registers");

        return client;
    }

    private @NotNull LobbyHost<LinkParticipant> host(@NotNull BeaconLinkClient host) throws IOException {
        return this.host(host, LinkAdmission.ALL);
    }

    private @NotNull LobbyHost<LinkParticipant> host(@NotNull BeaconLinkClient host, @NotNull LinkAdmission admission) throws IOException {
        LinkNetwork network = new LinkNetwork(host);
        List<RoomSlot> slots = List.of(RoomSlot.open(FIRST_SLOT, Team.NONE, FIRST_SLOT), RoomSlot.open(SECOND_SLOT, Team.NONE, SECOND_SLOT));
        RoomState room = RoomState.create(this.map, slots, ROOM_CAPACITY,
                                          GameOptions.DEFAULTS, SessionRules.turnBased(new TurnSchedule(FRAMES_PER_TURN, LATENCY_TURNS)));
        LobbyHost<LinkParticipant> lobby = new LobbyHost<>(network, this.clock, IDENTITY, this.codec, this.hostMaps, new StandardRoomRules(), room,
                                                           "host", "");
        HostedRoom published = (HostedRoom) lobby.publish(new LinkRoomDirectory(network, admission), "Evening game");

        this.lobbies.add(lobby);
        this.scenario.await(() -> published.getState() == HostedRoomState.PUBLISHED, "the room is published");
        this.scenario.addPollAction(lobby::poll);

        return lobby;
    }

    /**
     * Joins the room of a host found by the host's own search, which lists the rooms of the host's mod identity.
     */
    private @NotNull LobbyGuest<LinkParticipant> join(@NotNull BeaconLinkClient host, @NotNull BeaconLinkClient joiner, @NotNull String name) throws IOException {
        LinkRoomSearch search = host.searchRooms();

        this.scenario.await(search::isComplete, "the search completes");

        FoundRoom<LinkParticipant> found = search.getRooms().getFirst();
        LinkNetwork network = new LinkNetwork(joiner);
        LinkRoomJoin join = new LinkRoomDirectory(network).join(found, "");
        LobbyGuest<LinkParticipant> lobby = new LobbyGuest<>(network, join, this.clock,
                                                             name.equals("newer") ? NEWER_IDENTITY : IDENTITY, this.codec, new MemoryMaps(), name);

        this.lobbies.add(lobby);
        this.joins.add(join);
        this.scenario.addPollAction(lobby::poll);

        return lobby;
    }

    private void awaitMapPresent(@NotNull GameLobby<LinkParticipant> lobby) throws IOException {
        this.scenario.advanceUntil(() -> {
            RoomMember local = lobby.findLocalMember();

            return local != null && local.getMapState() == LobbyMapState.PRESENT;
        }, CONNECT_MILLIS, CHANNEL_STEP_MILLIS, "the joiner has the room's map");
    }

    @Test
    void three_members_through_a_relay_receive_the_map_start_the_same_game_and_carry_the_same_turns() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        BeaconLinkClient host = this.openClient(node, NatType.FULL_CONE, IDENTITY);
        BeaconLinkClient first = this.openClient(node, NatType.SYMMETRIC, IDENTITY);
        BeaconLinkClient second = this.openClient(node, NatType.SYMMETRIC, IDENTITY);

        this.playGame(host, first, second);

        Assertions.assertTrue(host.getRelayedCount() > 0, "the host relays for the symmetric pair");
    }

    @Test
    void two_connections_of_one_account_and_a_third_player_play_the_same_game() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        BeaconLinkClient host = this.openClient(node, NatType.FULL_CONE, IDENTITY);
        BeaconLinkClient first = this.openClient(node, NatType.PORT_RESTRICTED, IDENTITY);
        BeaconLinkClient second = this.scenario.openConnection(first, ParticipantIdentity.of(IDENTITY), List.of(ClientScenario.listed(node)));

        this.scenario.await(() -> second.findObservedAddress() != null, "the account's second connection registers");

        Assertions.assertEquals(first.getParticipant().getPlayer(), second.getParticipant().getPlayer());

        this.playGame(host, first, second);
    }

    /**
     * Plays a game of three members over the overlay: the host's room is the lobby, both guests receive the map, every member gets ready,
     * the start reaches everybody with the same session and participants, and the lockstep transports carry every turn to every member.
     */
    private void playGame(@NotNull BeaconLinkClient host, @NotNull BeaconLinkClient first, @NotNull BeaconLinkClient second) throws IOException {
        LobbyHost<LinkParticipant> hostLobby = this.host(host);
        LobbyGuest<LinkParticipant> firstLobby = this.join(host, first, "first");

        this.awaitMapPresent(firstLobby);

        LobbyGuest<LinkParticipant> secondLobby = this.join(host, second, "second");

        this.awaitMapPresent(secondLobby);

        for (GameLobby<LinkParticipant> lobby : List.of(firstLobby, secondLobby, hostLobby)) {
            lobby.request(RoomChange.ready(true));
        }

        this.scenario.advanceUntil(hostLobby::isReadyToStart, CONNECT_MILLIS, CHANNEL_STEP_MILLIS, "every member is ready and connected");

        Assertions.assertEquals(ROOM_CAPACITY, hostLobby.findRoom().getMembers().size());
        Assertions.assertTrue(first.getOverlay().getParticipants().contains(second.getParticipant()), "the joiners hold a channel to each other");

        NetworkGameStart<LinkParticipant> hostStart = hostLobby.start(SEED);

        this.scenario.advanceUntil(() -> firstLobby.getLobbyState() == LobbyState.STARTED && secondLobby.getLobbyState() == LobbyState.STARTED,
                                   CONNECT_MILLIS, CHANNEL_STEP_MILLIS, "the start reaches every member");

        List<NetworkGameStart<LinkParticipant>> starts = List.of(hostStart, requireStart(firstLobby), requireStart(secondLobby));
        List<LinkParticipant> participants = List.of(host.getParticipant(), first.getParticipant(), second.getParticipant());
        List<BeaconLinkClient> clients = List.of(host, first, second);
        List<Machine> machines = new ArrayList<>();

        for (int index = 0; index < starts.size(); index++) {
            NetworkGameStart<LinkParticipant> start = starts.get(index);

            Assertions.assertEquals(hostStart.getSessionId(), start.getSessionId());
            Assertions.assertFalse(start.isAuthenticatedByRoomKey(), "the channels of Beacon.Link authenticate the game datagrams");
            Assertions.assertEquals(participants, start.getRoutes().stream().map(PeerRoute::getAddress).toList());
            Assertions.assertEquals(index, start.getLocalPeer().getNumber());

            machines.add(new Machine(start.createTransport(new LinkNetwork(clients.get(index)), this.clock, TransportTimeouts.DEFAULTS), index));
        }

        for (Machine machine : machines) {
            this.scenario.addPollAction(machine::step);
        }

        this.scenario.advanceUntil(() -> machines.stream().allMatch(machine -> machine.received.size() == TURN_COUNT * machines.size()),
                                   GAME_MILLIS, CHANNEL_STEP_MILLIS, "every member receives every turn");

        List<String> expected = new ArrayList<>();

        for (int turn = 0; turn < TURN_COUNT; turn++) {
            for (int peer = 0; peer < machines.size(); peer++) {
                expected.add(peer + ":" + Arrays.hashCode(createTurn(peer, turn)));
            }
        }

        for (Machine machine : machines) {
            Assertions.assertEquals(expected, machine.received, "the turns in execution order at peer " + machine.peerNumber);
        }
    }

    @Test
    void the_room_admission_refuses_a_joiner_past_the_member_cap_and_its_join_ends_with_the_refusal() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        BeaconLinkClient host = this.openClient(node, NatType.FULL_CONE, IDENTITY);
        BeaconLinkClient first = this.openClient(node, NatType.PORT_RESTRICTED, IDENTITY);
        BeaconLinkClient second = this.openClient(node, NatType.PORT_RESTRICTED, IDENTITY);
        List<LinkParticipant> admitted = new ArrayList<>();
        LobbyHost<LinkParticipant> hostLobby = this.host(host, (room, channel) -> {
            if (!admitted.isEmpty()) {
                return JoinRefusal.ROOM_FULL;
            }

            admitted.add(channel.getPeer());

            return null;
        });
        LobbyGuest<LinkParticipant> firstLobby = this.join(host, first, "first");

        this.awaitMapPresent(firstLobby);

        LobbyGuest<LinkParticipant> secondLobby = this.join(host, second, "second");
        LinkRoomJoin secondJoin = this.joins.getLast();

        this.scenario.advanceUntil(() -> secondJoin.getState() == ChannelState.CLOSED, CONNECT_MILLIS, CHANNEL_STEP_MILLIS,
                                   "the host closes the refused joiner's channel");
        this.scenario.advanceUntil(() -> secondLobby.getLobbyState() != LobbyState.JOINING, CONNECT_MILLIS, CHANNEL_STEP_MILLIS,
                                   "the refused join ends");

        Assertions.assertEquals(List.of(first.getParticipant()), admitted);
        Assertions.assertEquals(ChannelState.OPEN, this.joins.getFirst().getState());
        Assertions.assertNull(this.joins.getFirst().findFailure());
        Assertions.assertEquals(ChannelFailure.JOIN_REFUSED, secondJoin.findFailure());
        Assertions.assertEquals(JoinRefusal.ROOM_FULL, secondJoin.findRefusal());
        Assertions.assertSame(second.getOverlay().findChannel(host.getParticipant()), secondJoin.getChannel());
        Assertions.assertEquals(LobbyState.REFUSED, secondLobby.getLobbyState());
        Assertions.assertEquals(JoinRefusal.ROOM_FULL, secondLobby.findRefusal());
        Assertions.assertEquals(2, hostLobby.findRoom().getMembers().size(), "the host and the admitted joiner");
    }

    @Test
    void join_the_host_refuses_ends_with_its_reason() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        BeaconLinkClient host = this.openClient(node, NatType.FULL_CONE, IDENTITY);
        BeaconLinkClient joiner = this.openClient(node, NatType.PORT_RESTRICTED, ClientScenario.createIdentity("1.0.1"));
        LobbyHost<LinkParticipant> hostLobby = this.host(host);
        LobbyGuest<LinkParticipant> lobby = this.join(host, joiner, "newer");

        this.scenario.advanceUntil(() -> lobby.getLobbyState() != LobbyState.JOINING, CONNECT_MILLIS, CHANNEL_STEP_MILLIS, "the join ends");

        LobbyFailure failure = lobby.findFailure();

        Assertions.assertEquals(LobbyState.REFUSED, lobby.getLobbyState());
        Assertions.assertEquals(JoinRefusal.MOD_VERSION, lobby.findRefusal());
        Assertions.assertNotNull(failure);
        Assertions.assertEquals(LobbyFailureKind.REFUSED, failure.getKind());
        Assertions.assertEquals(1, hostLobby.findRoom().getMembers().size());
    }

    @Test
    void join_of_a_pair_that_cannot_connect_ends_with_the_failure() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        BeaconLinkClient host = this.openClient(node, NatType.SYMMETRIC, IDENTITY);
        BeaconLinkClient joiner = this.openClient(node, NatType.SYMMETRIC, IDENTITY);

        this.host(host);

        LobbyGuest<LinkParticipant> lobby = this.join(host, joiner, "joiner");

        this.scenario.advanceUntil(() -> lobby.getLobbyState() != LobbyState.JOINING, CONNECT_MILLIS, CHANNEL_STEP_MILLIS, "the join ends");

        LobbyFailure failure = lobby.findFailure();
        ParticipantChannel channel = joiner.getOverlay().findChannel(host.getParticipant());

        Assertions.assertEquals(LobbyState.CLOSED, lobby.getLobbyState());
        Assertions.assertNull(lobby.findRefusal());
        Assertions.assertNotNull(failure);
        Assertions.assertEquals(LobbyFailureKind.HOST_UNREACHABLE, failure.getKind());
        Assertions.assertNotNull(channel);
        Assertions.assertEquals(ChannelFailure.PAIR_CANNOT_CONNECT, channel.findFailure());
        Assertions.assertEquals(ChannelFailure.PAIR_CANNOT_CONNECT, this.joins.getFirst().findFailure(), "the join shows the channel's failure");
    }
}
