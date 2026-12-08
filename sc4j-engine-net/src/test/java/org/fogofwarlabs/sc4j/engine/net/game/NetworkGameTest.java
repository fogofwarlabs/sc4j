package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.log.LogSink;
import org.fogofwarlabs.sc4j.base.log.Logging;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.net.transport.NetworkTransport;
import org.fogofwarlabs.sc4j.engine.net.transport.PeerRoute;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tests the headless network game on in-memory local networks with a manual clock: a guest finds the host's published room in the host's
 * directory and joins it, both machines reach the start through their network games alone (no poll order or transport set up by the caller),
 * pass a ready stage together, exchange a message, create the same game and run the same state hash every tick, log their session statistics
 * at most once a second until they leave, and both leave with a complete departure; the published room is withdrawn at the start. Two
 * machines without a lobby start from their own start sources through factories that wrap the transport, create the simulation, wrap the
 * session's inputs and create the session, and play the same game over the replaced layers. A factory that gives its game only after a ready
 * stage gets the transport, messages and start barrier at the start and its game, own simulation and wrapper once the stage passed; a leave
 * hands its reason code to the other machine, also from a machine that leaves before its game was created, which departs instead of being
 * dropped. A leave on a closed network, or a network that fails after the leave, does not throw and ends the departure at once. Four
 * machines of which three or all leave at the same time, each closed once it is finished, all finish by a complete departure within one
 * departure time, turn-based and tick-stamped.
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

    private static final @NotNull Pattern STATISTICS_LINE = Pattern.compile(
            "NetworkGame - NETWORK GAME: Peer (\\d+) at tick (\\d+), confirmed (\\d+), (\\w+) (\\d+), (\\d+) rollbacks, (\\d+) ticks run again, " +
            "(\\d+) mispredictions, (\\d+) held ticks\\."
    );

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

        private ReplacingFactory() {
            this.transport  = null;
            this.simulation = null;
            this.inputs     = null;
            this.session    = null;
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
                                                     @NotNull NetworkTransport transport, @NotNull CommandRegistry<? extends CommandType<?>> commands) {
            NetworkSession created = start.createSession(simulation, this.getInputsWrapper(), transport, commands, this.getDesyncListener(),
                                                         this.getDepartureListener());

            this.session = created;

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
     * Creates one machine's start of a room of one member per address in which the host (number {@code 0}) plays the scout's slot and the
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
        RoomState room = new RoomState(setup.getMap(), List.of(new RoomSlot(SCOUT_SLOT, SlotState.HUMAN, host, 0, SCOUT_SLOT, null)),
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

    private static void assertStatisticsLine(@NotNull String line, @NotNull LockstepPeer peer, @NotNull SessionStatistics statistics) {
        Matcher matcher = STATISTICS_LINE.matcher(line);

        Assertions.assertTrue(matcher.find(), line);
        Assertions.assertEquals(peer.getNumber(), Integer.parseInt(matcher.group(1)), line);
        Assertions.assertEquals(statistics.getTick(), Integer.parseInt(matcher.group(2)), line);
        Assertions.assertEquals(statistics.getConfirmedTick(), Integer.parseInt(matcher.group(3)), line);
        Assertions.assertEquals(statistics.getInputMode().name(), matcher.group(4), line);
        Assertions.assertEquals(statistics.getInputDelay(), Integer.parseInt(matcher.group(5)), line);
        Assertions.assertEquals(statistics.getRollbackCount(), Integer.parseInt(matcher.group(6)), line);
        Assertions.assertEquals(statistics.getResimulatedTicks(), Integer.parseInt(matcher.group(7)), line);
        Assertions.assertEquals(statistics.getMispredictionCount(), Integer.parseInt(matcher.group(8)), line);
        Assertions.assertEquals(statistics.getHeldTicks(), Integer.parseInt(matcher.group(9)), line);
    }

    private static void assertStatisticsIntervals(@NotNull List<@NotNull String> lines, @NotNull List<@NotNull Long> times, long startMillis) {
        Map<String, Long> previousTimes = new HashMap<>();

        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            long time = times.get(index);
            Matcher matcher = STATISTICS_LINE.matcher(line);

            Assertions.assertTrue(matcher.find(), line);

            long previous = previousTimes.getOrDefault(matcher.group(1), startMillis);

            Assertions.assertTrue(time - previous >= NetworkGame.STATISTICS_INTERVAL_MILLIS, "at most one log a second: " + line);
            previousTimes.put(matcher.group(1), time);
        }
    }


    private final @NotNull LockstepGameScenario scenario;

    private @Nullable LogSink statisticsSink;

    NetworkGameTest() {
        this.scenario = new LockstepGameScenario();

        this.statisticsSink = null;
    }

    @AfterEach
    void detachStatisticsSink() {
        LogSink attached = this.statisticsSink;

        if (attached != null) {
            Logging.removeSink(attached);
        }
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

        List<String> statisticsLines = new ArrayList<>();
        List<Long> statisticsTimes = new ArrayList<>();

        hostMaps.addMap(map, mapContents);

        this.statisticsSink = (level, line) -> {
            if (STATISTICS_LINE.matcher(line).find()) {
                statisticsLines.add(line);
                statisticsTimes.add(clock.getMillis());
            }
        };
        Logging.addSink(this.statisticsSink);

        RoomState room = RoomState.create(map, List.of(RoomSlot.open(SCOUT_SLOT, 0, SCOUT_SLOT)), 2, GameOptions.DEFAULTS,
                                          SessionRules.turnBased(new TurnSchedule(LockstepGameScenario.TICKS_PER_TURN, LockstepGameScenario.LATENCY_TURNS)));
        LobbyHost<InetSocketAddress> hostLobby = new LobbyHost<>(hostNetwork, clock, identity, codec, hostMaps, new ScenarioRules(),
                                                                 room, "host", "");
        PublishedRoom published = hostLobby.publish(new LanRoomDirectory(hostNetwork, clock, identity, List.of()), "Duel");

        try (NetworkGame<InetSocketAddress> host = new NetworkGame<>(hostLobby, clock, new ScenarioGames());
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

            try (NetworkGame<InetSocketAddress> guest = new NetworkGame<>(guestLobby, clock, new ScenarioGames())) {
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

                long startMillis = clock.getMillis();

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

                host.poll();
                guest.poll();

                int loggedCount = statisticsLines.size();

                host.poll();
                guest.poll();

                Assertions.assertEquals(loggedCount, statisticsLines.size(), "no second log within a second");

                clock.advance(NetworkGame.STATISTICS_INTERVAL_MILLIS);
                host.poll();
                guest.poll();

                Assertions.assertEquals(loggedCount + 2, statisticsLines.size(), "one log per machine once a second passed");
                assertStatisticsLine(statisticsLines.get(loggedCount), hostMessages.getLocalPeer(),
                                     Objects.requireNonNull(host.getNetworkSession()).getStatistics());
                assertStatisticsLine(statisticsLines.get(loggedCount + 1), guestMessages.getLocalPeer(),
                                     Objects.requireNonNull(guest.getNetworkSession()).getStatistics());
                assertStatisticsIntervals(statisticsLines, statisticsTimes, startMillis);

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

                int leftCount = statisticsLines.size();

                clock.advance(NetworkGame.STATISTICS_INTERVAL_MILLIS);
                host.poll();
                guest.poll();

                Assertions.assertEquals(leftCount, statisticsLines.size(), "a machine that left logs no statistics");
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

        try (NetworkGame<InetSocketAddress> host = new NetworkGame<>(hostSource, clock, new ScenarioGames(), hostFactory);
             NetworkGame<InetSocketAddress> guest = new NetworkGame<>(guestSource, clock, new ScenarioGames(), guestFactory)) {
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

        try (NetworkGame<InetSocketAddress> host = new NetworkGame<>(hostSource, clock, new ScenarioGames(), hostFactory);
             NetworkGame<InetSocketAddress> guest = new NetworkGame<>(guestSource, clock, new ScenarioGames(), guestFactory)) {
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

        try (NetworkGame<InetSocketAddress> host = new NetworkGame<>(hostSource, clock, new ScenarioGames());
             NetworkGame<InetSocketAddress> guest = new NetworkGame<>(guestSource, clock, new ScenarioGames(), guestFactory)) {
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
     * Plays {@value #MACHINE_COUNT} machines; each of the first ones leaves right after its {@value #TICK_COUNT}th tick, so they leave in the
     * same rounds, and is polled until it is finished, then closed, as a client does. The others play on. Every leaver must finish by a
     * complete departure, within one departure time of its leave, and a machine that plays on must take every departure.
     */
    private void assertLeavesFinishTogether(int leaverCount, @NotNull SessionRules rules) throws IOException {
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        ManualNetworkClock clock = new ManualNetworkClock();
        GameSetup setup = this.scenario.createSetup(LockstepGameScenario.SEED);
        byte[] roomKey = AuthenticatedDatagramLink.createKey();
        List<LanNetwork> networks = new ArrayList<>(MACHINE_COUNT);
        List<NetworkGame<InetSocketAddress>> games = new ArrayList<>(MACHINE_COUNT);

        for (int number = 0; number < MACHINE_COUNT; number++) {
            networks.add(new LanNetwork(memory.open()));
        }

        List<InetSocketAddress> addresses = networks.stream().map(LanNetwork::getLocalAddress).toList();

        try {
            for (int number = 0; number < MACHINE_COUNT; number++) {
                FixedStartSource source = new FixedStartSource(networks.get(number), createStart(setup, rules, roomKey, addresses, number));

                games.add(new NetworkGame<>(source, clock, new ScenarioGames()));
                games.getLast().poll();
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

            for (NetworkGame<InetSocketAddress> player : players) {
                PeerMessages<InetSocketAddress> messages = Objects.requireNonNull(player.getMessages());
                List<PeerDeparture> departures = Objects.requireNonNull(player.getNetworkSession()).getDepartures();

                Assertions.assertEquals(leaverCount, departures.size(), "a machine that plays on takes every departure");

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

        try (NetworkGame<InetSocketAddress> host = new NetworkGame<>(hostSource, clock, new ScenarioGames());
             NetworkGame<InetSocketAddress> guest = new NetworkGame<>(guestSource, clock, new ScenarioGames())) {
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
}
