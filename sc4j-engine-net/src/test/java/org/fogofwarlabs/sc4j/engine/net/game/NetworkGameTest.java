package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.game.tick.GameClock;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.net.transport.NetworkTransport;
import org.fogofwarlabs.sc4j.engine.net.transport.PeerRoute;
import org.fogofwarlabs.sc4j.engine.rollback.RollbackGameScenario;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.net.AuthenticatedDatagramLink;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.LanRoomDirectory;
import org.fogofwarlabs.sc4j.net.discovery.PublishedRoom;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.fogofwarlabs.sc4j.net.discovery.RoomSearch;
import org.fogofwarlabs.sc4j.net.test.ManualNetworkClock;
import org.fogofwarlabs.sc4j.net.transfer.ByteArrayTransferSource;
import org.fogofwarlabs.sc4j.net.transfer.TransferSource;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Tests the headless network game on in-memory local networks with a manual clock: finding and joining a room, the start, the same state hash
 * every tick, factories that replace the layers or give the game late, the pacing of the new ticks and leaves with complete departures.
 */
final class NetworkGameTest {
    private static final int DIGEST_LENGTH = 32;
    private static final int MAXIMUM_MAP_LENGTH = 1 << 24;
    private static final int SCOUT_SLOT = 3;

    private static final @NotNull String READY_STAGE = "ready";
    private static final byte @NotNull [] GREETING = {4, 2};

    private static final int SESSION_ID = 0x5C4_0001;
    private static final int GUEST_NUMBER = 1;
    private static final @NotNull DepartureReason OWN_LEAVE_REASON = DepartureReason.of(7);

    private static final int MACHINE_COUNT = 4;
    private static final int LEAVING_MACHINE_COUNT = 3;

    private static final int TICK_COUNT = 200;
    private static final long ROUND_MILLIS = 5L;
    private static final int ROUND_LIMIT = 50_000;

    private static final int PACED_TICK_MILLIS = 20;
    private static final int SLOWER_TICK_MILLIS = 50;
    private static final int PACED_ROUNDS = 40;

    private static final int TURN_LATENCY_TICKS = LockstepGameScenario.TICKS_PER_TURN * LockstepGameScenario.LATENCY_TURNS;
    private static final int WAITING_ROUNDS = 2;
    private static final int PREDICTING_ROUNDS = 4;

    private static final int FRAME_MILLIS = 5;
    private static final int FRAMES_PER_TICK = PACED_TICK_MILLIS / FRAME_MILLIS;

    private static final int STALL_MILLIS = 300;
    private static final int SETTLING_TICKS = 100;
    private static final int SETTLED_TICKS = 200;
    private static final int IN_STEP_TICKS = 1;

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
     * Gives the network games the scenario's game and commands.
     */
    private final class ScenarioGames implements GameSource {
        @Override
        public @NotNull Game createGame(@NotNull GameSetup setup) {
            try {
                return NetworkGameTest.this.scenario.createGame(setup);
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        }

        @Override
        public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
            return NetworkGameTest.this.scenario.getCommands();
        }
    }

    /**
     * Starts a game of its own without a lobby: the start it holds is there from its first poll on.
     */
    private static final class FixedStartSource implements GameStartSource<InetSocketAddress> {
        private final @NotNull GameNetwork<InetSocketAddress> network;
        private final @NotNull NetworkGameStart<InetSocketAddress> start;

        private boolean polled;
        private boolean closed;

        private FixedStartSource(@NotNull GameNetwork<InetSocketAddress> network, @NotNull NetworkGameStart<InetSocketAddress> start) {
            this.network = network;
            this.start   = start;

            this.polled = false;
            this.closed = false;
        }

        @Override
        public @NotNull GameNetwork<InetSocketAddress> getNetwork() {
            return this.network;
        }

        @Override
        public @Nullable NetworkGameStart<InetSocketAddress> getStart() {
            return this.polled ? this.start : null;
        }


        @Override
        public void poll() {
            this.polled = true;
        }

        @Override
        public void close() {
            this.closed = true;
        }
    }

    /**
     * Carries the turns over the engine's transport and counts the turns it sends and its polls.
     */
    private static final class WrappingTransport implements NetworkTransport {
        private final @NotNull NetworkTransport transport;

        private int sentTurns;
        private int polls;

        private WrappingTransport(@NotNull NetworkTransport transport) {
            this.transport = transport;

            this.sentTurns = 0;
            this.polls     = 0;
        }

        @Override
        public int getTurnsInTransit() {
            return this.transport.getTurnsInTransit();
        }

        @Override
        public @NotNull List<@NotNull LockstepPeer> getPeers() {
            return this.transport.getPeers();
        }

        @Override
        public int getHeldTurns(@NotNull LockstepPeer peer) {
            return this.transport.getHeldTurns(peer);
        }

        @Override
        public @Nullable WaitingState getWaitingState() {
            return this.transport.getWaitingState();
        }

        @Override
        public @Nullable PeerDeparture getLocalDeparture() {
            return this.transport.getLocalDeparture();
        }

        @Override
        public @Nullable PeerTiming getPeerTiming() {
            return this.transport.getPeerTiming();
        }

        @Override
        public boolean isDepartureComplete() {
            return this.transport.isDepartureComplete();
        }


        @Override
        public void sendTurn(byte @NotNull [] turn) {
            this.sentTurns++;
            this.transport.sendTurn(turn);
        }

        @Override
        public @Nullable List<@NotNull PeerTurn> receiveTurns() {
            return this.transport.receiveTurns();
        }

        @Override
        public byte @Nullable [] peekTurn(@NotNull LockstepPeer peer, int tick) {
            return this.transport.peekTurn(peer, tick);
        }

        @Override
        public @NotNull List<@NotNull PeerDeparture> takeDepartures() {
            return this.transport.takeDepartures();
        }

        @Override
        public void leave(@NotNull DepartureReason reason) {
            this.transport.leave(reason);
        }

        @Override
        public void dropWaitingPeers() {
            this.transport.dropWaitingPeers();
        }

        @Override
        public void poll() {
            this.polls++;
            this.transport.poll();
        }
    }

    /**
     * Runs the session's inputs as they are and counts the runs of a tick that prepare them.
     */
    private static final class CountingInputs implements TickInputs {
        private final @NotNull TickInputs sessionInputs;

        private int preparedTicks;

        private CountingInputs(@NotNull TickInputs sessionInputs) {
            this.sessionInputs = sessionInputs;

            this.preparedTicks = 0;
        }

        @Override
        public void prepare(@NotNull Game game, int tick) {
            this.preparedTicks++;
            this.sessionInputs.prepare(game, tick);
        }

        @Override
        public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
            this.sessionInputs.submitInputs(game, tick, sink);
        }
    }

    /**
     * Replaces the transport by a wrapping one, creates the simulation, wraps the session's inputs and creates a lockstep session through its
     * own hooks, and keeps what it created.
     */
    private static final class ReplacingFactory implements NetworkGameFactory<InetSocketAddress> {
        private @Nullable WrappingTransport transport;
        private @Nullable Simulation simulation;
        private @Nullable CountingInputs inputs;
        private @Nullable NetworkSession session;
        private @Nullable DesyncListener desyncListener;

        private ReplacingFactory() {
            this.transport      = null;
            this.simulation     = null;
            this.inputs         = null;
            this.session        = null;
            this.desyncListener = null;
        }

        @Override
        public @NotNull NetworkTransport createTransport(@NotNull NetworkGameStart<InetSocketAddress> start,
                                                         @NotNull GameNetwork<InetSocketAddress> network, @NotNull NetworkClock clock) {
            WrappingTransport created = new WrappingTransport(NetworkGameFactory.super.createTransport(start, network, clock));

            this.transport = created;

            return created;
        }

        @Override
        public @NotNull Simulation createSimulation(@NotNull Game game) {
            Simulation created = new Simulation(game);

            this.simulation = created;

            return created;
        }

        @Override
        public @NotNull SessionInputsWrapper getInputsWrapper() {
            return sessionInputs -> {
                CountingInputs created = new CountingInputs(sessionInputs);

                this.inputs = created;

                return created;
            };
        }

        @Override
        public @NotNull NetworkSession createSession(@NotNull Simulation simulation, @NotNull NetworkGameStart<InetSocketAddress> start,
                                                     @NotNull NetworkTransport transport, @NotNull CommandRegistry<? extends CommandType<?>> commands,
                                                     @NotNull DesyncListener desyncListener, @NotNull PeerDepartureListener departureListener) {
            NetworkSession created = start.createSession(simulation, this.getInputsWrapper(), transport, commands, desyncListener, departureListener);

            this.session        = created;
            this.desyncListener = desyncListener;

            return created;
        }
    }

    /**
     * Gives its network game's game only once the ready stage of its start barrier passed, creates the game's simulation with a tick listener
     * and runs a setup tick on it before the session exists, wraps the session's inputs, and keeps what it created.
     */
    private static final class LateGameFactory implements NetworkGameFactory<InetSocketAddress> {
        private @Nullable NetworkGame<InetSocketAddress> owner;
        private int askedCount;

        private @Nullable Simulation simulation;
        private @Nullable CountingInputs inputs;
        private int heardTicks;

        private LateGameFactory() {
            this.owner      = null;
            this.askedCount = 0;

            this.simulation = null;
            this.inputs     = null;
            this.heardTicks = 0;
        }

        @Override
        public @Nullable Game createGame(@NotNull NetworkGameStart<InetSocketAddress> start, @NotNull GameSource games) {
            NetworkGame<InetSocketAddress> current = this.owner;
            StartBarrier barrier = current == null ? null : current.getStartBarrier();

            this.askedCount++;

            if (barrier == null || !barrier.isPassed(READY_STAGE)) {
                return null;
            }

            Game created = games.createGame(start.getSetup());
            Simulation createdSimulation = new Simulation(created);

            createdSimulation.addTickListener((game, tick) -> this.heardTicks++);
            createdSimulation.setupTick();

            this.simulation = createdSimulation;

            return created;
        }

        @Override
        public @NotNull Simulation createSimulation(@NotNull Game game) {
            Simulation created = Objects.requireNonNull(this.simulation);

            Assertions.assertSame(game, created.getGame(), "the simulation of the factory's own game");

            return created;
        }

        @Override
        public @NotNull SessionInputsWrapper getInputsWrapper() {
            return sessionInputs -> {
                CountingInputs created = new CountingInputs(sessionInputs);

                this.inputs = created;

                return created;
            };
        }
    }

    /**
     * Holds the rules of the test room: the engine's defaults with the scenario's setup.
     */
    private final class ScenarioRules extends StandardRoomRules {
        @Override
        public @NotNull GameSetup createSetup(@NotNull RoomState room, long seed) {
            try {
                return NetworkGameTest.this.scenario.createSetup(seed);
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        }
    }

    private static @NotNull LockstepPeer findPeer(@NotNull PeerMessages<?> messages, int number) {
        for (LockstepPeer peer : messages.getPeers()) {
            if (peer.getNumber() == number) {
                return peer;
            }
        }

        return Assertions.fail("no participant " + number);
    }

    /**
     * Creates one machine's start of a room of one member per address in which the room host (peer number {@code 0}) plays the scout's slot and the
     * guests observe, with the machine's own participants.
     */
    private static @NotNull NetworkGameStart<InetSocketAddress> createStart(@NotNull GameSetup setup, @NotNull SessionRules rules,
                                                                            byte @NotNull [] roomKey,
                                                                            @NotNull List<@NotNull InetSocketAddress> addresses, int localNumber) {
        List<LockstepPeer> peers = new ArrayList<>(addresses.size());
        List<RoomMember> members = new ArrayList<>(addresses.size());
        List<PeerRoute<InetSocketAddress>> routes = new ArrayList<>(addresses.size());

        for (int number = 0; number < addresses.size(); number++) {
            LockstepPeer peer = new LockstepPeer(number);

            peers.add(peer);
            members.add(new RoomMember(peer, number == 0 ? "host" : "guest " + number));
            routes.add(new PeerRoute<>(peer, addresses.get(number)));
        }

        LockstepPeer host = peers.getFirst();
        RoomState room = new RoomState(setup.getMap(), List.of(new RoomSlot(SCOUT_SLOT, SlotState.HUMAN, host, Team.of(0), SCOUT_SLOT, null)),
                                       members, addresses.size(), GameOptions.DEFAULTS, rules);

        return new NetworkGameStart<>(SESSION_ID, roomKey, rules, setup, room, routes, peers.get(localNumber));
    }

    private static @NotNull List<@NotNull SessionRules> createLeaveRules() {
        return List.of(SessionRules.TICK_STAMPED_DEFAULTS,
                       SessionRules.turnBased(new TurnSchedule(LockstepGameScenario.TICKS_PER_TURN, LockstepGameScenario.LATENCY_TURNS)));
    }

    private static int countDepartures(@NotNull NetworkGame<InetSocketAddress> game) {
        return Objects.requireNonNull(game.getNetworkSession()).getDepartures().size();
    }

    private static int getTick(@NotNull NetworkGame<InetSocketAddress> game) {
        return Objects.requireNonNull(game.getNetworkSession()).getSimulation().getTick();
    }

    private static int getHeldTicks(@NotNull NetworkGame<InetSocketAddress> game) {
        return Objects.requireNonNull(game.getNetworkSession()).getStatistics().getHeldTicks();
    }

    /**
     * Runs frames of paced games: before each frame the clock advances by {@value #FRAME_MILLIS} ms and each game runs the ticks due after it.
     *
     * @param clock the clock of the games' networks
     * @param games the paced games
     * @param ticks the paced ticks whose time the frames take
     */
    private static void runPacedFrames(@NotNull ManualNetworkClock clock, @NotNull List<@NotNull NetworkGame<InetSocketAddress>> games, int ticks) {
        for (int frame = 0; frame < ticks * FRAMES_PER_TICK; frame++) {
            clock.advance(FRAME_MILLIS);

            for (NetworkGame<InetSocketAddress> game : games) {
                game.runDueTicks(FRAME_MILLIS);
            }
        }
    }

    /**
     * Runs one round of paced games: the clock advances by one paced tick and each game runs the ticks due after it.
     *
     * @param clock the clock of the games' networks
     * @param games the paced games
     * @return the new ticks each game ran, in the games' order
     */
    private static int @NotNull [] runPacedRound(@NotNull ManualNetworkClock clock, @NotNull List<@NotNull NetworkGame<InetSocketAddress>> games) {
        int[] ran = new int[games.size()];

        clock.advance(PACED_TICK_MILLIS);

        for (int index = 0; index < games.size(); index++) {
            ran[index] = games.get(index).runDueTicks(PACED_TICK_MILLIS);
        }

        return ran;
    }

    private static void closeAll(@NotNull List<@NotNull NetworkGame<InetSocketAddress>> games) {
        for (NetworkGame<InetSocketAddress> game : games) {
            game.close();
        }
    }


    private final @NotNull LockstepGameScenario scenario;

    NetworkGameTest() {
        this.scenario = new LockstepGameScenario();
    }

    @Test
    void two_machines_find_join_start_and_play_the_same_game_through_their_network_games() throws IOException {
        SessionIdentity identity = SessionIdentity.of("0.1", "duel", SemanticVersion.parse("1.0.0"),
                                                      new byte[DIGEST_LENGTH], new byte[DIGEST_LENGTH]);
        GameSetupCodec codec = new GameSetupCodec(List.of(this.scenario.getScenario().getWardens(), this.scenario.getScenario().getRaiders()),
                                                  List.of());
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        ManualNetworkClock clock = new ManualNetworkClock();
        MemoryMaps hostMaps = new MemoryMaps();
        byte[] mapContents = MapTestResources.read(MapTestResources.TWIN_ROCKS);
        MapReference map = this.scenario.createSetup(LockstepGameScenario.SEED).getMap();
        LanNetwork hostNetwork = new LanNetwork(memory.open());
        LanNetwork guestNetwork = new LanNetwork(memory.open());

        hostMaps.addMap(map, mapContents);

        RoomState room = RoomState.create(map, List.of(RoomSlot.open(SCOUT_SLOT, Team.of(0), SCOUT_SLOT)), 2, GameOptions.DEFAULTS,
                                          SessionRules.turnBased(new TurnSchedule(LockstepGameScenario.TICKS_PER_TURN, LockstepGameScenario.LATENCY_TURNS)));
        LobbyHost<InetSocketAddress> hostLobby = new LobbyHost<>(hostNetwork, clock, identity, codec, hostMaps, new ScenarioRules(),
                                                                 room, "host", "");
        PublishedRoom published = hostLobby.publish(new LanRoomDirectory(hostNetwork, clock, identity, List.of()), "Duel");

        try (NetworkGame<InetSocketAddress> host = new NetworkGame<>(new DirectWorkService().getRoot(), hostLobby, clock, new ScenarioGames());
             LanRoomDirectory directory = new LanRoomDirectory(guestNetwork, clock, identity, List.of(hostNetwork.getLocalAddress()))) {
            RoomSearch<InetSocketAddress> search = directory.search();

            for (int round = 0; round < ROUND_LIMIT && !search.isComplete(); round++) {
                host.poll();
                directory.poll();
                clock.advance(ROUND_MILLIS);
            }

            Assertions.assertEquals("Duel", search.getRooms().getFirst().getDescription().getRoomName());
            Assertions.assertEquals("host", search.getRooms().getFirst().getDescription().getHostName());

            RoomJoin<InetSocketAddress> join = directory.join(search.getRooms().getFirst(), "");
            LobbyGuest<InetSocketAddress> guestLobby = new LobbyGuest<>(guestNetwork, join, clock, identity, codec, new MemoryMaps(), "guest");

            try (NetworkGame<InetSocketAddress> guest = new NetworkGame<>(new DirectWorkService().getRoot(), guestLobby, clock,
                                                                          new ScenarioGames())) {
                for (int round = 0; round < ROUND_LIMIT && !hostLobby.isReadyToStart(); round++) {
                    RoomMember local = guestLobby.getLocalMember();

                    if (local != null && local.getMapState() == LobbyMapState.PRESENT && !local.isReady()) {
                        guestLobby.request(RoomChange.ready(true));
                        hostLobby.request(RoomChange.ready(true));
                    }

                    host.poll();
                    guest.poll();
                    directory.poll();
                    clock.advance(ROUND_MILLIS);
                }

                Assertions.assertTrue(hostLobby.isReadyToStart());
                Assertions.assertNull(host.getGame());

                host.start(LockstepGameScenario.SEED);

                Assertions.assertTrue(host.isStarted());
                Assertions.assertTrue(published.isWithdrawn(), "the start withdraws the published room");

                StartBarrier hostBarrier = Objects.requireNonNull(host.getStartBarrier());

                hostBarrier.report(READY_STAGE);

                for (int round = 0; round < ROUND_LIMIT && !(guest.isStarted() && hostBarrier.isPassed(READY_STAGE)); round++) {
                    StartBarrier guestBarrier = guest.getStartBarrier();

                    if (guestBarrier != null && !guestBarrier.isReported(READY_STAGE)) {
                        Assertions.assertFalse(hostBarrier.isPassed(READY_STAGE), "the ready stage awaits the guest");
                        guestBarrier.report(READY_STAGE);
                    }

                    host.poll();
                    guest.poll();
                    clock.advance(ROUND_MILLIS);
                }

                PeerMessages<InetSocketAddress> hostMessages = Objects.requireNonNull(host.getMessages());
                PeerMessages<InetSocketAddress> guestMessages = Objects.requireNonNull(guest.getMessages());
                LockstepPeer guestPeer = findPeer(hostMessages, guestMessages.getLocalPeer().getNumber());

                Assertions.assertTrue(hostBarrier.isPassed(READY_STAGE));

                hostMessages.send(PeerMessages.FIRST_GAME_CHANNEL, GREETING, List.of(guestPeer));

                List<Long> hostHashes = new ArrayList<>();
                List<Long> guestHashes = new ArrayList<>();

                for (int round = 0; round < ROUND_LIMIT && (hostHashes.size() < TICK_COUNT || guestHashes.size() < TICK_COUNT); round++) {
                    if (hostHashes.size() < TICK_COUNT && host.runTick()) {
                        hostHashes.add(Objects.requireNonNull(host.getGame()).computeStateHash());
                    }

                    if (guestHashes.size() < TICK_COUNT && guest.isStarted() && guest.runTick()) {
                        guestHashes.add(Objects.requireNonNull(guest.getGame()).computeStateHash());
                    }

                    if (!guest.isStarted()) {
                        guest.poll();
                    }

                    clock.advance(ROUND_MILLIS);
                }

                PeerMessage greeting = guestMessages.receive(PeerMessages.FIRST_GAME_CHANNEL);

                Assertions.assertEquals(TICK_COUNT, hostHashes.size());
                Assertions.assertEquals(hostHashes, guestHashes, "the same state hash every tick");
                Assertions.assertNotNull(greeting);
                Assertions.assertSame(findPeer(guestMessages, hostMessages.getLocalPeer().getNumber()), greeting.getSender());
                Assertions.assertArrayEquals(GREETING, greeting.getBytes());
                Assertions.assertNull(guest.getLocalPlayer(), "the guest observes");
                Assertions.assertNotNull(host.getLocalPlayer());

                host.leave();
                guest.leave();

                for (int round = 0; round < ROUND_LIMIT && !(host.isDepartureComplete() && guest.isDepartureComplete()); round++) {
                    host.poll();
                    guest.poll();
                    clock.advance(ROUND_MILLIS);
                }

                Assertions.assertTrue(host.isDepartureComplete() && guest.isDepartureComplete());
                Assertions.assertTrue(hostMessages.isDeparted(guestPeer), "the guest's departure leaves the messages");
                Assertions.assertTrue(host.isFinished() && guest.isFinished());
                Assertions.assertFalse(host.runTick(), "a machine that left runs no tick");
            }
        }
    }

    @Test
    void a_game_with_its_own_start_source_plays_over_the_transport_and_session_its_factory_replaced() throws IOException {
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        ManualNetworkClock clock = new ManualNetworkClock();
        LanNetwork hostNetwork = new LanNetwork(memory.open());
        LanNetwork guestNetwork = new LanNetwork(memory.open());
        GameSetup setup = this.scenario.createSetup(LockstepGameScenario.SEED);
        SessionRules rules = SessionRules.turnBased(new TurnSchedule(LockstepGameScenario.TICKS_PER_TURN, LockstepGameScenario.LATENCY_TURNS));
        byte[] roomKey = AuthenticatedDatagramLink.createKey();
        List<InetSocketAddress> addresses = List.of(hostNetwork.getLocalAddress(), guestNetwork.getLocalAddress());
        FixedStartSource hostSource = new FixedStartSource(hostNetwork, createStart(setup, rules, roomKey, addresses, 0));
        FixedStartSource guestSource = new FixedStartSource(guestNetwork, createStart(setup, rules, roomKey, addresses, GUEST_NUMBER));
        ReplacingFactory hostFactory = new ReplacingFactory();
        ReplacingFactory guestFactory = new ReplacingFactory();

        try (NetworkGame<InetSocketAddress> host = new NetworkGame<>(new DirectWorkService().getRoot(), hostSource, clock, new ScenarioGames(),
                                                                     hostFactory);
             NetworkGame<InetSocketAddress> guest = new NetworkGame<>(new DirectWorkService().getRoot(), guestSource, clock, new ScenarioGames(),
                                                                      guestFactory)) {
            Assertions.assertSame(hostSource, host.getStartSource());
            Assertions.assertFalse(host.isStarted(), "a source without a start starts nothing");

            host.poll();
            guest.poll();

            Assertions.assertTrue(host.isStarted() && guest.isStarted(), "the first poll takes the source's start");

            for (NetworkGame<InetSocketAddress> game : List.of(host, guest)) {
                ReplacingFactory factory = game == host ? hostFactory : guestFactory;
                NetworkSession session = Objects.requireNonNull(factory.session);

                Assertions.assertSame(factory.transport, game.getTransport());
                Assertions.assertSame(session, game.getNetworkSession());
                Assertions.assertSame(factory.simulation, session.getSimulation());
                Assertions.assertSame(game.getGame(), session.getSimulation().getGame());
            }

            StartBarrier hostBarrier = Objects.requireNonNull(host.getStartBarrier());
            StartBarrier guestBarrier = Objects.requireNonNull(guest.getStartBarrier());

            hostBarrier.report(READY_STAGE);
            guestBarrier.report(READY_STAGE);

            for (int round = 0; round < ROUND_LIMIT && !(hostBarrier.isPassed(READY_STAGE) && guestBarrier.isPassed(READY_STAGE)); round++) {
                host.poll();
                guest.poll();
                clock.advance(ROUND_MILLIS);
            }

            PeerMessages<InetSocketAddress> hostMessages = Objects.requireNonNull(host.getMessages());
            PeerMessages<InetSocketAddress> guestMessages = Objects.requireNonNull(guest.getMessages());

            Assertions.assertTrue(hostBarrier.isPassed(READY_STAGE) && guestBarrier.isPassed(READY_STAGE));

            hostMessages.send(PeerMessages.FIRST_GAME_CHANNEL, GREETING, List.of(findPeer(hostMessages, GUEST_NUMBER)));

            List<Long> hostHashes = new ArrayList<>();
            List<Long> guestHashes = new ArrayList<>();

            for (int round = 0; round < ROUND_LIMIT && (hostHashes.size() < TICK_COUNT || guestHashes.size() < TICK_COUNT); round++) {
                if (hostHashes.size() < TICK_COUNT && host.runTick()) {
                    hostHashes.add(Objects.requireNonNull(host.getGame()).computeStateHash());
                }

                if (guestHashes.size() < TICK_COUNT && guest.runTick()) {
                    guestHashes.add(Objects.requireNonNull(guest.getGame()).computeStateHash());
                }

                clock.advance(ROUND_MILLIS);
            }

            PeerMessage greeting = guestMessages.receive(PeerMessages.FIRST_GAME_CHANNEL);

            Assertions.assertEquals(TICK_COUNT, hostHashes.size());
            Assertions.assertEquals(hostHashes, guestHashes, "the same state hash every tick");
            Assertions.assertNotNull(greeting);
            Assertions.assertArrayEquals(GREETING, greeting.getBytes());
            Assertions.assertNotNull(host.getLocalPlayer());
            Assertions.assertNull(guest.getLocalPlayer(), "the guest observes");

            for (ReplacingFactory factory : List.of(hostFactory, guestFactory)) {
                WrappingTransport transport = Objects.requireNonNull(factory.transport);

                Assertions.assertTrue(transport.sentTurns > 0, "the session sends its turns through the wrapping transport");
                Assertions.assertTrue(transport.polls > 0, "the game polls the wrapping transport");
                Assertions.assertEquals(TICK_COUNT, Objects.requireNonNull(factory.inputs).preparedTicks, "every tick runs the wrapped inputs");
            }

            host.leave();
            guest.leave();

            for (int round = 0; round < ROUND_LIMIT && !(host.isDepartureComplete() && guest.isDepartureComplete()); round++) {
                host.poll();
                guest.poll();
                clock.advance(ROUND_MILLIS);
            }

            Assertions.assertTrue(host.isDepartureComplete() && guest.isDepartureComplete());
        }

        Assertions.assertTrue(hostSource.closed && guestSource.closed, "the game closes its start source");
    }

    @Test
    void a_desync_the_session_reports_reaches_the_added_listeners_in_order_and_not_a_removed_one() throws IOException {
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        ManualNetworkClock clock = new ManualNetworkClock();
        LanNetwork hostNetwork = new LanNetwork(memory.open());
        LanNetwork guestNetwork = new LanNetwork(memory.open());
        GameSetup setup = this.scenario.createSetup(LockstepGameScenario.SEED);
        SessionRules rules = SessionRules.turnBased(new TurnSchedule(LockstepGameScenario.TICKS_PER_TURN, LockstepGameScenario.LATENCY_TURNS));
        byte[] roomKey = AuthenticatedDatagramLink.createKey();
        List<InetSocketAddress> addresses = List.of(hostNetwork.getLocalAddress(), guestNetwork.getLocalAddress());
        FixedStartSource hostSource = new FixedStartSource(hostNetwork, createStart(setup, rules, roomKey, addresses, 0));
        ReplacingFactory hostFactory = new ReplacingFactory();
        List<String> heard = new ArrayList<>();
        DesyncListener removed = (mismatch, tick, count) -> heard.add("removed");

        try (NetworkGame<InetSocketAddress> host = new NetworkGame<>(new DirectWorkService().getRoot(), hostSource, clock, new ScenarioGames(),
                                                                     hostFactory)) {
            host.addDesyncListener((mismatch, tick, count) -> heard.add("first " + mismatch.getTick() + " " + tick + " " + count));
            host.addDesyncListener(removed);
            host.addDesyncListener((mismatch, tick, count) -> heard.add("second " + mismatch.getTick() + " " + tick + " " + count));
            host.removeDesyncListener(removed);
            host.poll();

            DesyncListener sessionListener = Objects.requireNonNull(hostFactory.desyncListener, "the factory created the session");

            sessionListener.onDesync(SyncMismatch.ofNoLocalValue(new LockstepPeer(GUEST_NUMBER), 4, 1L), 6, 1);

            Assertions.assertEquals(List.of("first 4 6 1", "second 4 6 1"), heard);
        }
    }

    @Test
    void a_game_created_after_its_ready_stage_plays_on_its_factorys_simulation_and_leaves_with_its_reason() throws IOException {
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        ManualNetworkClock clock = new ManualNetworkClock();
        LanNetwork hostNetwork = new LanNetwork(memory.open());
        LanNetwork guestNetwork = new LanNetwork(memory.open());
        GameSetup setup = this.scenario.createSetup(LockstepGameScenario.SEED);
        SessionRules rules = SessionRules.turnBased(new TurnSchedule(LockstepGameScenario.TICKS_PER_TURN, LockstepGameScenario.LATENCY_TURNS));
        byte[] roomKey = AuthenticatedDatagramLink.createKey();
        List<InetSocketAddress> addresses = List.of(hostNetwork.getLocalAddress(), guestNetwork.getLocalAddress());
        FixedStartSource hostSource = new FixedStartSource(hostNetwork, createStart(setup, rules, roomKey, addresses, 0));
        FixedStartSource guestSource = new FixedStartSource(guestNetwork, createStart(setup, rules, roomKey, addresses, GUEST_NUMBER));
        LateGameFactory hostFactory = new LateGameFactory();
        LateGameFactory guestFactory = new LateGameFactory();

        try (NetworkGame<InetSocketAddress> host = new NetworkGame<>(new DirectWorkService().getRoot(), hostSource, clock, new ScenarioGames(),
                                                                     hostFactory);
             NetworkGame<InetSocketAddress> guest = new NetworkGame<>(new DirectWorkService().getRoot(), guestSource, clock, new ScenarioGames(),
                                                                      guestFactory)) {
            hostFactory.owner  = host;
            guestFactory.owner = guest;

            host.poll();
            guest.poll();

            for (NetworkGame<InetSocketAddress> game : List.of(host, guest)) {
                Assertions.assertNotNull(game.getStart());
                Assertions.assertNotNull(game.getTransport(), "the transport runs from the start");
                Assertions.assertNotNull(game.getMessages(), "the messages run from the start");
                Assertions.assertNotNull(game.getStartBarrier(), "the start barrier runs from the start");
                Assertions.assertFalse(game.isStarted(), "no game before the factory gives it");
                Assertions.assertNull(game.getGame());
                Assertions.assertFalse(game.runTick());
                Assertions.assertFalse(game.update());

                Objects.requireNonNull(game.getStartBarrier()).report(READY_STAGE);
            }

            for (int round = 0; round < ROUND_LIMIT && !(host.isStarted() && guest.isStarted()); round++) {
                host.poll();
                guest.poll();
                clock.advance(ROUND_MILLIS);
            }

            Assertions.assertTrue(host.isStarted() && guest.isStarted(), "the poll after the ready stage creates the game");

            for (NetworkGame<InetSocketAddress> game : List.of(host, guest)) {
                LateGameFactory factory = game == host ? hostFactory : guestFactory;
                Simulation simulation = Objects.requireNonNull(factory.simulation);

                Assertions.assertTrue(factory.askedCount > 1, "the factory is asked at every poll until it gives the game");
                Assertions.assertSame(simulation, Objects.requireNonNull(game.getNetworkSession()).getSimulation());
                Assertions.assertSame(game.getGame(), simulation.getGame());
            }

            List<Long> hostHashes = new ArrayList<>();
            List<Long> guestHashes = new ArrayList<>();

            for (int round = 0; round < ROUND_LIMIT && (hostHashes.size() < TICK_COUNT || guestHashes.size() < TICK_COUNT); round++) {
                if (hostHashes.size() < TICK_COUNT && host.runTick()) {
                    hostHashes.add(Objects.requireNonNull(host.getGame()).computeStateHash());
                }

                if (guestHashes.size() < TICK_COUNT && guest.runTick()) {
                    guestHashes.add(Objects.requireNonNull(guest.getGame()).computeStateHash());
                }

                clock.advance(ROUND_MILLIS);
            }

            Assertions.assertEquals(TICK_COUNT, hostHashes.size());
            Assertions.assertEquals(hostHashes, guestHashes, "the same state hash every tick");

            for (LateGameFactory factory : List.of(hostFactory, guestFactory)) {
                Assertions.assertEquals(TICK_COUNT, Objects.requireNonNull(factory.inputs).preparedTicks, "every tick runs the wrapped inputs");
                Assertions.assertEquals(TICK_COUNT, factory.heardTicks, "a listener added before the session hears every tick");
            }

            NetworkSession guestSession = Objects.requireNonNull(guest.getNetworkSession());

            host.leave(OWN_LEAVE_REASON);

            for (int round = 0; round < ROUND_LIMIT && (guestSession.getDepartures().isEmpty() || !host.isDepartureComplete()); round++) {
                guest.runTick();
                host.poll();
                clock.advance(ROUND_MILLIS);
            }

            PeerDeparture departure = guestSession.getDepartures().getFirst();

            Assertions.assertEquals(0, departure.getPeer().getNumber());
            Assertions.assertEquals(DepartureKind.LEFT, departure.getKind());
            Assertions.assertEquals(OWN_LEAVE_REASON, departure.getReason(), "the other machine takes the leave's reason code");
            Assertions.assertTrue(host.isDepartureComplete());
        }
    }

    @Test
    void a_machine_that_leaves_before_its_game_is_created_departs_with_its_reason_and_creates_no_game() throws IOException {
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        ManualNetworkClock clock = new ManualNetworkClock();
        LanNetwork hostNetwork = new LanNetwork(memory.open());
        LanNetwork guestNetwork = new LanNetwork(memory.open());
        GameSetup setup = this.scenario.createSetup(LockstepGameScenario.SEED);
        SessionRules rules = SessionRules.turnBased(new TurnSchedule(LockstepGameScenario.TICKS_PER_TURN, LockstepGameScenario.LATENCY_TURNS));
        byte[] roomKey = AuthenticatedDatagramLink.createKey();
        List<InetSocketAddress> addresses = List.of(hostNetwork.getLocalAddress(), guestNetwork.getLocalAddress());
        FixedStartSource hostSource = new FixedStartSource(hostNetwork, createStart(setup, rules, roomKey, addresses, 0));
        FixedStartSource guestSource = new FixedStartSource(guestNetwork, createStart(setup, rules, roomKey, addresses, GUEST_NUMBER));
        LateGameFactory guestFactory = new LateGameFactory();

        try (NetworkGame<InetSocketAddress> host = new NetworkGame<>(new DirectWorkService().getRoot(), hostSource, clock, new ScenarioGames());
             NetworkGame<InetSocketAddress> guest = new NetworkGame<>(new DirectWorkService().getRoot(), guestSource, clock, new ScenarioGames(),
                                                                      guestFactory)) {
            guestFactory.owner = guest;

            host.poll();
            guest.poll();

            Assertions.assertTrue(host.isStarted(), "the default factory gives the game at once");
            Assertions.assertFalse(guest.isStarted());

            guest.leave(OWN_LEAVE_REASON);

            Assertions.assertTrue(guest.isLeft());

            NetworkSession hostSession = Objects.requireNonNull(host.getNetworkSession());
            PeerMessages<InetSocketAddress> hostMessages = Objects.requireNonNull(host.getMessages());
            LockstepPeer guestPeer = findPeer(hostMessages, GUEST_NUMBER);
            int hostTicks = 0;

            for (int round = 0; round < ROUND_LIMIT && hostTicks < TICK_COUNT; round++) {
                if (host.runTick()) {
                    hostTicks++;
                }

                guest.poll();
                clock.advance(ROUND_MILLIS);
            }

            Assertions.assertEquals(TICK_COUNT, hostTicks, "the host plays on without the guest");
            Assertions.assertEquals(1, hostSession.getDepartures().size());

            PeerDeparture departure = hostSession.getDepartures().getFirst();

            Assertions.assertSame(guestPeer, departure.getPeer());
            Assertions.assertEquals(DepartureKind.LEFT, departure.getKind(), "the others take a departure, not a drop");
            Assertions.assertEquals(OWN_LEAVE_REASON, departure.getReason());
            Assertions.assertTrue(hostMessages.isDeparted(guestPeer), "the guest's leave departs from the messages");
            Assertions.assertTrue(guest.isDepartureComplete() && guest.isFinished());
            Assertions.assertNull(guest.getGame(), "a machine that left creates no game");
            Assertions.assertNull(guestFactory.simulation);
            Assertions.assertFalse(guest.runTick());
        }
    }

    @Test
    void machines_that_leave_at_the_same_time_finish_together_while_another_plays_on() throws IOException {
        for (SessionRules rules : createLeaveRules()) {
            this.assertLeavesFinishTogether(LEAVING_MACHINE_COUNT, rules);
        }
    }

    @Test
    void machines_that_all_leave_at_the_same_time_finish_together() throws IOException {
        for (SessionRules rules : createLeaveRules()) {
            this.assertLeavesFinishTogether(MACHINE_COUNT, rules);
        }
    }

    /**
     * Plays {@value #MACHINE_COUNT} machines; each of the first {@code leaverCount} leaves right after its {@value #TICK_COUNT}th tick, is
     * polled until it is finished and is then closed, while the others play on. Asserts that every leaver finishes by a complete departure
     * within one departure time of its leave and that every machine that plays on takes every departure, which each of its departure listeners
     * hears.
     */
    private void assertLeavesFinishTogether(int leaverCount, @NotNull SessionRules rules) throws IOException {
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        ManualNetworkClock clock = new ManualNetworkClock();
        GameSetup setup = this.scenario.createSetup(LockstepGameScenario.SEED);
        byte[] roomKey = AuthenticatedDatagramLink.createKey();
        List<LanNetwork> networks = new ArrayList<>(MACHINE_COUNT);
        List<NetworkGame<InetSocketAddress>> games = new ArrayList<>(MACHINE_COUNT);
        List<List<PeerDeparture>> firstHeard = new ArrayList<>(MACHINE_COUNT);
        List<List<PeerDeparture>> secondHeard = new ArrayList<>(MACHINE_COUNT);

        for (int number = 0; number < MACHINE_COUNT; number++) {
            networks.add(new LanNetwork(memory.open()));
        }

        List<InetSocketAddress> addresses = networks.stream().map(LanNetwork::getLocalAddress).toList();

        try {
            for (int number = 0; number < MACHINE_COUNT; number++) {
                FixedStartSource source = new FixedStartSource(networks.get(number), createStart(setup, rules, roomKey, addresses, number));

                List<PeerDeparture> first = new ArrayList<>();
                List<PeerDeparture> second = new ArrayList<>();

                games.add(new NetworkGame<>(new DirectWorkService().getRoot(), source, clock, new ScenarioGames()));
                games.getLast().addDepartureListener((departure, tick) -> first.add(departure));
                games.getLast().addDepartureListener((departure, tick) -> second.add(departure));
                games.getLast().poll();
                firstHeard.add(first);
                secondHeard.add(second);
            }

            List<NetworkGame<InetSocketAddress>> players = games.subList(leaverCount, MACHINE_COUNT);
            int[] ticks = new int[MACHINE_COUNT];
            long[] leftMillis = new long[leaverCount];
            long[] finishedMillis = new long[leaverCount];
            boolean[] complete = new boolean[leaverCount];

            Arrays.fill(finishedMillis, -1L);

            for (int round = 0; round < ROUND_LIMIT && (Arrays.stream(finishedMillis).anyMatch(millis -> millis < 0L) ||
                                                        players.stream().anyMatch(player -> countDepartures(player) < leaverCount)); round++) {
                for (int number = 0; number < MACHINE_COUNT; number++) {
                    NetworkGame<InetSocketAddress> game = games.get(number);

                    if (number >= leaverCount) {
                        game.runTick();
                    } else if (!game.isLeft()) {
                        if (game.runTick() && ++ticks[number] == TICK_COUNT) {
                            game.leave();
                            leftMillis[number] = clock.getMillis();
                        }
                    } else if (finishedMillis[number] < 0L) {
                        game.poll();

                        if (game.isFinished()) {
                            finishedMillis[number] = clock.getMillis();
                            complete[number]       = game.isDepartureComplete();
                            game.close();
                        }
                    }
                }

                clock.advance(ROUND_MILLIS);
            }

            for (int index = 0; index < leaverCount; index++) {
                long departureMillis = finishedMillis[index] - leftMillis[index];

                Assertions.assertTrue(complete[index], rules.getKind() + ": leaver " + index + " finishes by a complete departure");
                Assertions.assertTrue(departureMillis < NetworkGame.DEPARTURE_MILLIS,
                                      rules.getKind() + ": leaver " + index + " finishes within one departure time: " + departureMillis + " ms");
            }

            for (int number = leaverCount; number < MACHINE_COUNT; number++) {
                NetworkGame<InetSocketAddress> player = games.get(number);
                PeerMessages<InetSocketAddress> messages = Objects.requireNonNull(player.getMessages());
                List<PeerDeparture> departures = Objects.requireNonNull(player.getNetworkSession()).getDepartures();

                Assertions.assertEquals(leaverCount, departures.size(), "a machine that plays on takes every departure");
                Assertions.assertEquals(departures, firstHeard.get(number), "the first departure listener hears every departure");
                Assertions.assertEquals(departures, secondHeard.get(number), "the second departure listener hears every departure");

                for (PeerDeparture departure : departures) {
                    Assertions.assertEquals(DepartureKind.LEFT, departure.getKind(), "a leave is taken as a departure, not a drop");
                    Assertions.assertTrue(messages.isDeparted(departure.getPeer()));
                }
            }
        } finally {
            for (NetworkGame<InetSocketAddress> game : games) {
                game.close();
            }
        }
    }

    @Test
    void leave_should_end_the_departure_at_once_when_the_network_is_closed() throws IOException {
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        ManualNetworkClock clock = new ManualNetworkClock();
        LanNetwork hostNetwork = new LanNetwork(memory.open());
        LanNetwork guestNetwork = new LanNetwork(memory.open());
        GameSetup setup = this.scenario.createSetup(LockstepGameScenario.SEED);
        SessionRules rules = SessionRules.turnBased(new TurnSchedule(LockstepGameScenario.TICKS_PER_TURN, LockstepGameScenario.LATENCY_TURNS));
        byte[] roomKey = AuthenticatedDatagramLink.createKey();
        List<InetSocketAddress> addresses = List.of(hostNetwork.getLocalAddress(), guestNetwork.getLocalAddress());
        FixedStartSource hostSource = new FixedStartSource(hostNetwork, createStart(setup, rules, roomKey, addresses, 0));
        FixedStartSource guestSource = new FixedStartSource(guestNetwork, createStart(setup, rules, roomKey, addresses, GUEST_NUMBER));

        try (NetworkGame<InetSocketAddress> host = new NetworkGame<>(new DirectWorkService().getRoot(), hostSource, clock, new ScenarioGames());
             NetworkGame<InetSocketAddress> guest = new NetworkGame<>(new DirectWorkService().getRoot(), guestSource, clock,
                                                                      new ScenarioGames())) {
            host.poll();
            guest.poll();

            int hostTicks = 0;
            int guestTicks = 0;

            for (int round = 0; round < ROUND_LIMIT && (hostTicks < TICK_COUNT || guestTicks < TICK_COUNT); round++) {
                if (hostTicks < TICK_COUNT && host.runTick()) {
                    hostTicks++;
                }

                if (guestTicks < TICK_COUNT && guest.runTick()) {
                    guestTicks++;
                }

                clock.advance(ROUND_MILLIS);
            }

            Assertions.assertEquals(TICK_COUNT, guestTicks, "the game runs before the network closes");

            guestNetwork.close();

            Assertions.assertThrows(UncheckedIOException.class, guest::runTick, "a closed network fails a machine that plays");
            Assertions.assertDoesNotThrow(() -> guest.leave(OWN_LEAVE_REASON), "a closed network does not fail the leave");
            Assertions.assertTrue(guest.isLeft());
            Assertions.assertTrue(guest.isDepartureComplete() && guest.isFinished(), "the departure on a closed network ends at once");
            Assertions.assertDoesNotThrow(guest::poll);
            Assertions.assertDoesNotThrow(guest::finish);
            Assertions.assertFalse(guest.runTick(), "a machine that left runs no tick");

            host.leave();

            Assertions.assertFalse(host.isDepartureComplete(), "the host's departure awaits the guest");

            hostNetwork.close();

            Assertions.assertDoesNotThrow(host::poll, "a network that fails after the leave does not fail the poll");
            Assertions.assertTrue(host.isDepartureComplete() && host.isFinished(), "the departure ends once the network failed");
        }
    }

    @Test
    void a_network_game_runs_the_new_ticks_its_tick_rate_allows_and_follows_a_change_of_the_rate() throws IOException {
        ManualNetworkClock clock = new ManualNetworkClock();
        SessionRules rules = SessionRules.turnBased(new TurnSchedule(LockstepGameScenario.TICKS_PER_TURN, LockstepGameScenario.LATENCY_TURNS));
        List<NetworkGame<InetSocketAddress>> games = this.openPacedGames(1, rules, clock);
        NetworkGame<InetSocketAddress> game = games.getFirst();
        GameClock gameClock = Objects.requireNonNull(game.getGame()).getClock();
        long halfTick = PACED_TICK_MILLIS / 2;

        try {
            SimulationPacer pacer = Objects.requireNonNull(game.getPacer());
            int ran = 0;

            Assertions.assertSame(gameClock, pacer.getGameClock(), "the pacer follows the game's clock");

            for (int round = 0; round < PACED_ROUNDS; round++) {
                clock.advance(halfTick);
                ran += game.runDueTicks(halfTick);
            }

            Assertions.assertEquals(PACED_ROUNDS / 2, ran, "one tick per tick duration, however often the client asks");
            Assertions.assertEquals(ran, getTick(game));

            gameClock.setTickRate(TickRate.ofMilliseconds(SLOWER_TICK_MILLIS));

            int slower = 0;

            for (int round = 0; round < PACED_ROUNDS; round++) {
                clock.advance(halfTick);
                slower += game.runDueTicks(halfTick);
            }

            Assertions.assertEquals(TickRate.ofMilliseconds(SLOWER_TICK_MILLIS), pacer.getTickRate());
            Assertions.assertEquals(PACED_ROUNDS * halfTick / SLOWER_TICK_MILLIS, slower, "the ticks follow the game's new tick rate");
            Assertions.assertEquals(ran + slower, getTick(game));
        } finally {
            closeAll(games);
        }
    }

    @Test
    void a_network_game_keeps_the_time_of_ticks_that_wait_for_a_turn_and_catches_up() throws IOException {
        ManualNetworkClock clock = new ManualNetworkClock();
        SessionRules rules = SessionRules.turnBased(new TurnSchedule(LockstepGameScenario.TICKS_PER_TURN, LockstepGameScenario.LATENCY_TURNS));
        List<NetworkGame<InetSocketAddress>> games = this.openPacedGames(2, rules, clock);
        NetworkGame<InetSocketAddress> host = games.getFirst();
        NetworkGame<InetSocketAddress> guest = games.getLast();

        try {
            int hostTicks = 0;
            int waits = 0;

            for (int round = 0; round < PACED_ROUNDS; round++) {
                hostTicks += runPacedRound(clock, games)[0];
            }

            Assertions.assertEquals(PACED_ROUNDS, hostTicks, "both machines run one tick a round");

            // The guest stops running ticks: the host runs on into its turns in transit, then waits.
            for (int round = 0; round < TURN_LATENCY_TICKS + WAITING_ROUNDS; round++) {
                clock.advance(PACED_TICK_MILLIS);

                int ran = host.runDueTicks(PACED_TICK_MILLIS);

                guest.poll();
                hostTicks += ran;
                waits += ran == 0 ? 1 : 0;
            }

            Assertions.assertTrue(waits > 0 && waits < NetworkGameFactory.DEFAULT_LAG_TICKS, "the host waits for the guest's turns: " + waits);

            int guestTicks = 0;

            while (guest.runTick()) {
                guestTicks++;
            }

            Assertions.assertTrue(guestTicks > 0, "the guest catches up unpaced");

            int caughtUp = runPacedRound(clock, games)[0];

            hostTicks += caughtUp;

            Assertions.assertEquals(waits + 1, caughtUp, "the ticks that waited keep their time and run once the turns arrived");
            Assertions.assertEquals(PACED_ROUNDS + TURN_LATENCY_TICKS + WAITING_ROUNDS + 1, hostTicks, "the host lost no time");
            Assertions.assertEquals(hostTicks, getTick(host));
        } finally {
            closeAll(games);
        }
    }

    @Test
    void the_ticks_a_rollback_runs_again_are_not_paced() throws IOException {
        ManualNetworkClock clock = new ManualNetworkClock();
        List<NetworkGame<InetSocketAddress>> games = this.openPacedGames(2, RollbackGameScenario.RULES, clock);
        NetworkGame<InetSocketAddress> host = games.getFirst();
        NetworkGame<InetSocketAddress> guest = games.getLast();

        try {
            int guestTicks = 0;

            for (int round = 0; round < PACED_ROUNDS; round++) {
                guestTicks += runPacedRound(clock, games)[1];
            }

            // The host holds its ticks while the guest predicts the host's inputs; then the host orders its scout at its earlier tick.
            for (int round = 0; round < PREDICTING_ROUNDS; round++) {
                clock.advance(PACED_TICK_MILLIS);
                host.poll();
                guestTicks += guest.runDueTicks(PACED_TICK_MILLIS);
            }

            this.scenario.submitScoutOrder(Objects.requireNonNull(host.getGame()),
                                           Objects.requireNonNull(Objects.requireNonNull(host.getSession()).getCommandSink()));

            while (getTick(host) < getTick(guest)) {
                Assertions.assertTrue(host.runTick(), "the host catches up unpaced");
            }

            for (int round = 0; round < PACED_ROUNDS; round++) {
                guestTicks += runPacedRound(clock, games)[1];
            }

            SessionStatistics statistics = Objects.requireNonNull(guest.getNetworkSession()).getStatistics();
            int rounds = PACED_ROUNDS + PREDICTING_ROUNDS + PACED_ROUNDS;

            Assertions.assertTrue(statistics.getRollbackCount() > 0 && statistics.getResimulatedTicks() > 0, statistics.toString());
            Assertions.assertEquals(rounds - statistics.getHeldTicks(), guestTicks, "one new tick a round less the held ones");
            Assertions.assertEquals(guestTicks, getTick(guest));
        } finally {
            closeAll(games);
        }
    }

    @Test
    void machines_that_fell_out_of_step_in_a_stall_hold_until_they_run_in_step_again() throws IOException {
        ManualNetworkClock clock = new ManualNetworkClock();
        List<NetworkGame<InetSocketAddress>> games = this.openPacedGames(2, RollbackGameScenario.RULES, clock);
        NetworkGame<InetSocketAddress> host = games.getFirst();
        NetworkGame<InetSocketAddress> guest = games.getLast();

        try {
            runPacedFrames(clock, games, PACED_ROUNDS);

            // The guest stalls: it neither runs nor polls, then takes the stalled time in one update.
            for (int frame = 0; frame < STALL_MILLIS / FRAME_MILLIS; frame++) {
                clock.advance(FRAME_MILLIS);
                host.runDueTicks(FRAME_MILLIS);
            }

            guest.runDueTicks(STALL_MILLIS);
            runPacedFrames(clock, games, SETTLING_TICKS);

            int hostHeld = getHeldTicks(host);
            int guestHeld = getHeldTicks(guest);
            int hostTick = getTick(host);

            runPacedFrames(clock, games, SETTLED_TICKS);

            Assertions.assertTrue(hostHeld + guestHeld > 0, "the machine ahead after the stall holds ticks");
            Assertions.assertEquals(hostHeld, getHeldTicks(host), "the host holds no more ticks once both run in step");
            Assertions.assertEquals(guestHeld, getHeldTicks(guest), "the guest holds no more ticks once both run in step");
            Assertions.assertEquals(hostTick + SETTLED_TICKS, getTick(host), "one tick per tick duration once both run in step");
            Assertions.assertTrue(Math.abs(getTick(host) - getTick(guest)) <= IN_STEP_TICKS, getTick(host) + " " + getTick(guest));
        } finally {
            closeAll(games);
        }
    }

    /**
     * Opens the network games of machines that play one game on an in-memory network: the first machine plays the scout's slot, the others
     * observe. Each game is created and its clock set to {@value #PACED_TICK_MILLIS} ms ticks.
     *
     * @param machineCount the machines that play the game
     * @param rules        the rules of the game's session
     * @param clock        the clock of the games' networks
     * @return the opened network games, in machine order
     * @throws IOException if a machine's network cannot be opened
     */
    private @NotNull List<@NotNull NetworkGame<InetSocketAddress>> openPacedGames(int machineCount, @NotNull SessionRules rules,
                                                                                  @NotNull ManualNetworkClock clock) throws IOException {
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        GameSetup setup = this.scenario.createSetup(LockstepGameScenario.SEED);
        byte[] roomKey = AuthenticatedDatagramLink.createKey();
        List<LanNetwork> networks = new ArrayList<>(machineCount);
        List<InetSocketAddress> addresses = new ArrayList<>(machineCount);
        List<NetworkGame<InetSocketAddress>> games = new ArrayList<>(machineCount);

        for (int index = 0; index < machineCount; index++) {
            LanNetwork network = new LanNetwork(memory.open());

            networks.add(network);
            addresses.add(network.getLocalAddress());
        }

        for (int index = 0; index < machineCount; index++) {
            FixedStartSource source = new FixedStartSource(networks.get(index), createStart(setup, rules, roomKey, addresses, index));

            games.add(new NetworkGame<>(new DirectWorkService().getRoot(), source, clock, new ScenarioGames()));
        }

        for (NetworkGame<InetSocketAddress> game : games) {
            Assertions.assertNull(game.getPacer(), "no pacer before the game is created");
            Assertions.assertEquals(0, game.runDueTicks(PACED_TICK_MILLIS), "the call that creates the game runs no tick");
            Assertions.assertNotNull(game.getPacer());

            Objects.requireNonNull(game.getGame()).getClock().setTickRate(TickRate.ofMilliseconds(PACED_TICK_MILLIS));
        }

        return games;
    }
}
