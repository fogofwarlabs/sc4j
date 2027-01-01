package org.fogofwarlabs.sc4j.beaconlink.overlay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.beaconlink.api.*;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.beaconlink.test.nat.NatType;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGameFactory;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.net.*;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.transfer.ByteArrayTransferSource;
import org.fogofwarlabs.sc4j.net.transfer.TransferSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Tests network games over the Beacon.Link overlay of sessions that stay open after the games, on 127.0.0.1 behind emulated NATs: a started
 * game that closes removes its participants from the overlay on both sides, after a normal end and after the host left first, and the guest
 * then joins the next room of the same host.
 */
final class OverlayNetworkGameTest {
    private static final @NotNull SessionIdentity IDENTITY = ClientScenario.createIdentity("1.0.0");

    private static final long CHANNEL_STEP_MILLIS = 100L;
    private static final long CONNECT_MILLIS = 30_000L;
    /**
     * The time the guest plays on after the host left, longer than the overlay's reopen interval of a kept participant.
     */
    private static final long PLAY_ON_MILLIS = 5_000L;

    private static final int MAP_LENGTH = 1000;
    private static final int MAXIMUM_MAP_LENGTH = 1 << 16;

    private static final int ROOM_CAPACITY = 2;
    private static final int FIRST_SLOT = 0;
    private static final int SECOND_SLOT = 1;

    private static final long SEED = 20261211L;
    private static final int FRAMES_PER_TURN = 2;
    private static final int LATENCY_TURNS = 2;

    private static final @NotNull String UNUSED_MESSAGE = "The game is never created.";

    /**
     * Holds one map in memory, which every machine has.
     */
    private static final class MemoryMaps implements LobbyMaps {
        private final @NotNull MapReference map;
        private final byte @NotNull [] contents;

        private MemoryMaps(@NotNull MapReference map, byte @NotNull [] contents) {
            this.map      = map;
            this.contents = contents;
        }

        @Override
        public boolean hasMap(@NotNull MapReference map) {
            return this.map.isSameMap(map);
        }

        @Override
        public @Nullable TransferSource openMap(@NotNull MapReference map) {
            return this.hasMap(map) ? new ByteArrayTransferSource(this.contents) : null;
        }

        @Override
        public @NotNull MapReceiver createReceiver(@NotNull MapReference map) {
            return new MemoryMapReceiver(MAXIMUM_MAP_LENGTH, received -> {
            });
        }
    }

    /**
     * Gives no game: the network games of the test run their start, transport and messages without a simulation.
     */
    private static final class NoGames implements GameSource {
        @Override
        public @NotNull Game createGame(@NotNull GameSetup setup) {
            throw Exceptions.newUnsupportedOperationException(UNUSED_MESSAGE);
        }

        @Override
        public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
            throw Exceptions.newUnsupportedOperationException(UNUSED_MESSAGE);
        }
    }

    /**
     * Creates the engine's transport and messages and never the game.
     */
    private static final class NoGameFactory implements NetworkGameFactory<LinkParticipant> {
        @Override
        public @Nullable Game createGame(@NotNull NetworkGameStart<LinkParticipant> start, @NotNull GameSource games) {
            return null;
        }
    }

    /**
     * Shows the network of a session that outlives the games on it: the scenario polls the session, and closing the view closes only the
     * ports it opened.
     */
    private static final class SessionView implements GameNetwork<LinkParticipant> {
        private final @NotNull LinkNetwork network;
        private final @NotNull List<@NotNull DatagramLink<LinkParticipant>> links;

        private SessionView(@NotNull LinkNetwork network) {
            this.network = network;
            this.links   = new ArrayList<>();
        }

        @Override
        public @NotNull LinkParticipant getLocalAddress() {
            return this.network.getLocalAddress();
        }

        @Override
        public @NotNull AddressCodec<LinkParticipant> getAddressCodec() {
            return this.network.getAddressCodec();
        }

        @Override
        public @NotNull PeerReachability<LinkParticipant> getReachability() {
            return this.network.getReachability();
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
        public @NotNull DatagramLink<LinkParticipant> openPort(int port) {
            DatagramLink<LinkParticipant> link = this.network.openPort(port);

            this.links.add(link);

            return link;
        }

        @Override
        public void poll() {
        }

        @Override
        public void close() {
            for (DatagramLink<LinkParticipant> link : this.links) {
                IgnoreException.execute(
                        link::close
                );
            }

            this.links.clear();
        }
    }

    /**
     * Holds one machine's network game and its poll in the scenario.
     */
    private final class Machine {
        private final @NotNull NetworkGame<LinkParticipant> game;
        private final ClientScenario.@NotNull PollAction action;

        private boolean closed;

        private Machine(@NotNull GameStartSource<LinkParticipant> source) {
            this.game   = new NetworkGame<>(new DirectWorkService().getRoot(), source, OverlayNetworkGameTest.this.clock, new NoGames(),
                                            new NoGameFactory());
            this.action = this.game::poll;

            this.closed = false;

            OverlayNetworkGameTest.this.scenario.addPollAction(this.action);
        }

        private void close() {
            if (this.closed) {
                return;
            }

            this.closed = true;

            OverlayNetworkGameTest.this.scenario.removePollAction(this.action);
            this.game.close();
        }
    }

    private static void assertParticipant(@NotNull BeaconLinkClient client, @NotNull BeaconLinkClient other) {
        Assertions.assertTrue(client.getOverlay().getParticipants().contains(other.getParticipant()), "the game keeps the other machine");
    }

    private static void assertNoParticipant(@NotNull BeaconLinkClient client, @NotNull BeaconLinkClient other) {
        Assertions.assertFalse(client.getOverlay().getParticipants().contains(other.getParticipant()), "the closed game removes the other machine");
        Assertions.assertNull(client.getOverlay().findChannel(other.getParticipant()));
    }


    private final @NotNull ClientScenario scenario;
    private final @NotNull NetworkClock clock;

    private final @NotNull GameSetupCodec codec;
    private final @NotNull MapReference map;
    private final @NotNull MemoryMaps maps;

    private final @NotNull List<@NotNull Machine> machines;

    OverlayNetworkGameTest() {
        byte[] mapContents = new byte[MAP_LENGTH];

        new SplittableRandom(SEED).nextBytes(mapContents);

        this.scenario = new ClientScenario();
        this.clock    = this.scenario.getClock()::getEpochMillis;

        this.codec = new GameSetupCodec(List.of(new Faction(ContentId.of("test", "north")), new Faction(ContentId.of("test", "south"))), List.of());
        this.map   = MapReference.create("Ford", mapContents);
        this.maps  = new MemoryMaps(this.map, mapContents);

        this.machines = new ArrayList<>();
    }

    @AfterEach
    void closeScenario() {
        for (Machine machine : this.machines) {
            machine.close();
        }

        this.scenario.close();
    }

    private @NotNull BeaconLinkClient openClient(@NotNull PeerSocket node, @NotNull NatType type) throws IOException {
        BeaconLinkClient client = this.scenario.openClient(ParticipantIdentity.of(IDENTITY), List.of(ClientScenario.listed(node)),
                                                           this.scenario.openNat(type).openEndpoint());

        this.scenario.await(() -> client.findObservedAddress() != null, "the client registers");

        return client;
    }

    /**
     * Publishes a room of the host on a view of its network and opens the room's network game.
     */
    private @NotNull Machine host(@NotNull LinkNetwork network, @NotNull String roomName) throws IOException {
        List<RoomSlot> slots = List.of(RoomSlot.open(FIRST_SLOT, Team.NONE, FIRST_SLOT), RoomSlot.open(SECOND_SLOT, Team.NONE, SECOND_SLOT));
        RoomState room = RoomState.create(this.map, slots, ROOM_CAPACITY,
                                          GameOptions.DEFAULTS, SessionRules.turnBased(new TurnSchedule(FRAMES_PER_TURN, LATENCY_TURNS)));
        LobbyHost<LinkParticipant> lobby = new LobbyHost<>(new SessionView(network), this.clock, IDENTITY, this.codec, this.maps,
                                                           new StandardRoomRules(), room, "host", "");
        HostedRoom published = (HostedRoom) lobby.publish(new LinkRoomDirectory(network), roomName);
        Machine machine = new Machine(lobby);

        this.machines.add(machine);
        this.scenario.await(() -> published.getState() == HostedRoomState.PUBLISHED, "the room is published");

        return machine;
    }

    /**
     * Joins the room of a host by its name on a view of the guest's network and opens the room's network game.
     */
    private @NotNull Machine join(@NotNull BeaconLinkClient host, @NotNull LinkNetwork network, @NotNull String roomName) throws IOException {
        LinkRoomSearch search = host.searchRooms();

        this.scenario.await(() -> search.isComplete() &&
                                  search.getRooms().stream().anyMatch(room -> room.getDescription().getRoomName().equals(roomName)),
                            "the search finds the room");

        FoundRoom<LinkParticipant> found = search.getRooms().stream()
                                                 .filter(room -> room.getDescription().getRoomName().equals(roomName)).findFirst().orElseThrow();
        LinkRoomJoin join = new LinkRoomDirectory(network).join(found, "");
        Machine machine = new Machine(new LobbyGuest<>(new SessionView(network), join, this.clock, IDENTITY, this.codec, this.maps, "guest"));

        this.machines.add(machine);

        return machine;
    }

    /**
     * Opens a room of the host, joins it and waits until the guest is in the room.
     */
    private @NotNull List<@NotNull Machine> openRoom(@NotNull BeaconLinkClient host, @NotNull LinkNetwork hostNetwork,
                                                     @NotNull LinkNetwork guestNetwork, @NotNull String roomName) throws IOException {
        Machine hostMachine = this.host(hostNetwork, roomName);
        Machine guestMachine = this.join(host, guestNetwork, roomName);
        GameLobby<LinkParticipant> hostLobby = (GameLobby<LinkParticipant>) hostMachine.game.getStartSource();
        GameLobby<LinkParticipant> guestLobby = (GameLobby<LinkParticipant>) guestMachine.game.getStartSource();

        this.scenario.advanceUntil(() -> {
            RoomMember local = guestLobby.findLocalMember();

            return local != null && local.getMapState() == LobbyMapState.PRESENT && hostLobby.findRoom().getMembers().size() == ROOM_CAPACITY;
        }, CONNECT_MILLIS, CHANNEL_STEP_MILLIS, "the guest is in the room with the map");

        return List.of(hostMachine, guestMachine);
    }

    /**
     * Opens a room of the host, joins it and starts its game: both machines create the transport, which keeps the other machine.
     */
    private @NotNull List<@NotNull Machine> startGame(@NotNull BeaconLinkClient host, @NotNull LinkNetwork hostNetwork,
                                                      @NotNull LinkNetwork guestNetwork, @NotNull String roomName) throws IOException {
        List<Machine> room = this.openRoom(host, hostNetwork, guestNetwork, roomName);
        Machine hostMachine = room.getFirst();
        Machine guestMachine = room.getLast();
        LobbyHost<LinkParticipant> hostLobby = (LobbyHost<LinkParticipant>) hostMachine.game.getStartSource();
        GameLobby<LinkParticipant> guestLobby = (GameLobby<LinkParticipant>) guestMachine.game.getStartSource();

        guestLobby.request(RoomChange.ready(true));
        hostLobby.request(RoomChange.ready(true));

        this.scenario.advanceUntil(hostLobby::isReadyToStart, CONNECT_MILLIS, CHANNEL_STEP_MILLIS, "both machines are ready and connected");

        hostMachine.game.start(SEED);

        this.scenario.advanceUntil(() -> guestMachine.game.findTransport() != null, CONNECT_MILLIS, CHANNEL_STEP_MILLIS,
                                   "the start reaches the guest");

        return room;
    }

    @Test
    void a_closed_game_removes_its_participants_from_both_overlays_and_the_guest_joins_the_host_again() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        BeaconLinkClient host = this.openClient(node, NatType.FULL_CONE);
        BeaconLinkClient guest = this.openClient(node, NatType.PORT_RESTRICTED);
        LinkNetwork hostNetwork = new LinkNetwork(host);
        LinkNetwork guestNetwork = new LinkNetwork(guest);
        List<Machine> game = this.startGame(host, hostNetwork, guestNetwork, "First game");
        Machine hostMachine = game.getFirst();
        Machine guestMachine = game.getLast();

        assertParticipant(host, guest);
        assertParticipant(guest, host);

        ParticipantChannel hostChannel = host.getOverlay().findChannel(guest.getParticipant());
        ParticipantChannel guestChannel = guest.getOverlay().findChannel(host.getParticipant());

        hostMachine.game.leave();
        guestMachine.game.leave();

        this.scenario.advanceUntil(() -> hostMachine.game.isFinished() && guestMachine.game.isFinished(), CONNECT_MILLIS, CHANNEL_STEP_MILLIS,
                                   "both machines finish their departure");

        hostMachine.close();
        guestMachine.close();

        assertNoParticipant(host, guest);
        assertNoParticipant(guest, host);
        Assertions.assertNotNull(hostChannel);
        Assertions.assertNotNull(guestChannel);
        Assertions.assertEquals(ChannelState.CLOSED, hostChannel.getState(), "the host's channel of the game is closed");
        Assertions.assertEquals(ChannelState.CLOSED, guestChannel.getState(), "the guest's channel of the game is closed");

        this.openRoom(host, hostNetwork, guestNetwork, "Second game");
    }

    @Test
    void a_guest_whose_host_left_closes_its_game_and_joins_the_hosts_next_room() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        BeaconLinkClient host = this.openClient(node, NatType.FULL_CONE);
        BeaconLinkClient guest = this.openClient(node, NatType.PORT_RESTRICTED);
        LinkNetwork hostNetwork = new LinkNetwork(host);
        LinkNetwork guestNetwork = new LinkNetwork(guest);
        List<Machine> game = this.startGame(host, hostNetwork, guestNetwork, "First game");
        Machine hostMachine = game.getFirst();
        Machine guestMachine = game.getLast();

        hostMachine.game.leave();

        this.scenario.advanceUntil(hostMachine.game::isFinished, CONNECT_MILLIS, CHANNEL_STEP_MILLIS, "the host finishes its departure");

        hostMachine.close();

        assertNoParticipant(host, guest);

        this.scenario.advance(PLAY_ON_MILLIS);

        guestMachine.game.leave();

        this.scenario.advanceUntil(guestMachine.game::isFinished, CONNECT_MILLIS, CHANNEL_STEP_MILLIS, "the guest finishes its departure");

        guestMachine.close();

        assertNoParticipant(guest, host);

        this.openRoom(host, hostNetwork, guestNetwork, "Second game");
    }
}
