package org.fogofwarlabs.sc4j.demo.net;

import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomSearch;
import org.fogofwarlabs.sc4j.beaconlink.api.ParticipantIdentity;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.beaconlink.test.nat.NatType;
import org.fogofwarlabs.sc4j.demo.content.DemoContent;
import org.fogofwarlabs.sc4j.demo.game.DemoGameScenario;
import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.demo.map.DemoMaps;
import org.fogofwarlabs.sc4j.demo.order.DemoOrders;
import org.fogofwarlabs.sc4j.demo.rules.DemoRules;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.lockstep.InMemoryLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommand;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplay;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.NetworkSession;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.fogofwarlabs.sc4j.engine.session.SessionRoster;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Tests the demo's two-player lockstep games over the engine's in-memory network, over the UDP transport on 127.0.0.1 and over Beacon.Link on
 * 127.0.0.1 behind emulated NATs (two players with a direct channel; two players and an observer, with the symmetric pair relayed by the
 * host), started from the demo's lobby with the joiner's faction choice: the machines play the same game to its end with the same state hash
 * after every tick, the same outcome and no desync, each person's scout order runs on every machine at the same tick and changes the game from
 * that tick on, and every machine records the same replay, which plays back with every checkpoint. Two people who train a worker and cancel it
 * get the same state hashes and replay on both machines, the gold back and no worker made.
 */
final class DemoLockstepTest {
    private static final long SEED = 20261108L;
    private static final int CHECKPOINT_INTERVAL = 100;

    private static final int ORDER_TICK = 240;
    private static final int PERSON_COUNT = 2;
    private static final long NOT_RUN = -1L;

    private static final long WAIT_SECONDS = 120L;
    private static final long LINK_MILLIS = 60_000L;
    private static final long LINK_STEP_MILLIS = 100L;

    private static final int QUEUE_TRAIN_TICK = 120;
    private static final int QUEUE_CANCEL_TICK = 140;
    private static final int QUEUE_GAME_TICKS = 400;
    private static final int START_WORKERS = 4;
    /**
     * The commands each person submits in the queue game: one training and one cancel.
     */
    private static final int QUEUE_COMMANDS_PER_PERSON = 2;

    private static final @NotNull String @NotNull [] TOWN_HALLS = {"hearthstead", "ember-lodge"};
    private static final @NotNull String @NotNull [] WORKERS = {"tiller", "grubber"};

    /**
     * Holds one machine of a game in this JVM: its game session, the recording, the state hash after every tick it ran and, for the person of
     * each slot, the scout order and the tick at which this machine ran it.
     */
    private static final class Machine {
        /**
         * Creates the machine of a room's started network game.
         */
        private static @NotNull Machine of(@NotNull DemoLobby<?> room) {
            Game game = room.getNetworkGame().getGame();
            GameSession session = room.getNetworkGame().getSession();
            GameRecording recording = room.getRecording();

            Assertions.assertNotNull(game, "the room's game started");
            Assertions.assertNotNull(session, "the room's game started");
            Assertions.assertNotNull(recording, "the room's game started");

            return new Machine(game, session, recording);
        }


        private final @NotNull Game game;
        private final @NotNull GameSession session;
        private final @NotNull GameRecording recording;

        private final @NotNull List<@NotNull Long> tickHashes;

        private final @Nullable IssueOrderCommand @NotNull [] scoutOrders;
        private final long @NotNull [] scoutTicks;

        private boolean ordered;
        private boolean trained;
        private boolean cancelled;

        private Machine(@NotNull Game game, @NotNull GameSession session, @NotNull GameRecording recording) {
            this.game      = game;
            this.session   = session;
            this.recording = recording;

            this.tickHashes = new ArrayList<>();

            this.scoutOrders = new IssueOrderCommand[PERSON_COUNT];
            this.scoutTicks  = new long[PERSON_COUNT];

            this.ordered   = false;
            this.trained   = false;
            this.cancelled = false;

            Arrays.fill(this.scoutTicks, NOT_RUN);
        }

        /**
         * Runs the next tick if its turns arrived; the person sends a worker to scout once at the order tick.
         */
        private void step(@NotNull DemoGames games, @NotNull DemoOrders orders, @NotNull DemoLobby<?> room) {
            if (this.isDone()) {
                pollRoom(room);

                return;
            }

            this.order(games, orders);

            if (room.getNetworkGame().runTick()) {
                this.recordTick(orders);
            }
        }

        private void step(@NotNull DemoGames games, @NotNull DemoOrders orders) {
            if (this.isDone()) {
                return;
            }

            this.order(games, orders);

            if (this.session.runTick()) {
                this.recordTick(orders);
            }
        }

        /**
         * Creates the scout order of the person of each slot at the order tick, the same on every machine, and submits the local person's.
         */
        private void order(@NotNull DemoGames games, @NotNull DemoOrders orders) {
            Player person = this.session.getLocalPlayer();
            CommandSink sink = this.session.getCommandSink();

            if (this.ordered || person == null || sink == null || this.game.getClock().getGameTime() != ORDER_TICK) {
                return;
            }

            for (int slot = 0; slot < PERSON_COUNT; slot++) {
                this.scoutOrders[slot] = games.createScoutOrder(this.game, this.game.getPlayer(slot));
            }

            IssueOrderCommand command = this.scoutOrders[person.getIndex()];

            Assertions.assertNotNull(command, "the person has a worker and the map another start location");

            sink.submit(person, orders.getOrderCommand(), command);
            this.ordered = true;
        }

        /**
         * Records the state hash of the tick that ran and the tick at which each scout first runs its move order to the scout target.
         */
        private void recordTick(@NotNull DemoOrders orders) {
            this.tickHashes.add(this.game.computeStateHash());

            for (int slot = 0; slot < PERSON_COUNT; slot++) {
                IssueOrderCommand command = this.scoutOrders[slot];
                Unit scout = command == null ? null : this.game.getPool(Unit.KIND).resolve(command.getUnit());

                if (this.scoutTicks[slot] == NOT_RUN && scout != null &&
                    this.game.getSystem(OrderSystem.KEY).getOrderType(scout) == orders.getMove() &&
                    this.game.getSystem(OrderSystem.KEY).getOrderTargetX(scout) == command.getTargetX() &&
                    this.game.getSystem(OrderSystem.KEY).getOrderTargetY(scout) == command.getTargetY()) {
                    this.scoutTicks[slot] = this.game.getClock().getGameTime();
                }
            }
        }

        private boolean isDone() {
            return this.game.getOutcome().isGameOver() || this.game.getClock().getGameTime() >= DemoGameScenario.TICK_LIMIT;
        }

        /**
         * Runs the next tick up to the queue game's last tick if its turns arrived; the person trains a worker at the town hall at the train
         * tick and cancels the front queue entry at the cancel tick.
         */
        private void stepQueue(@NotNull DemoContent content) {
            Player person = this.session.getLocalPlayer();
            CommandSink sink = this.session.getCommandSink();
            int tick = this.game.getClock().getGameTime();

            if (tick >= QUEUE_GAME_TICKS || person == null || sink == null) {
                return;
            }

            DemoOrders orders = content.getOrders();
            Unit hall = DemoGameScenario.findUnit(this.game, person, TOWN_HALLS[person.getIndex()]);

            Assertions.assertNotNull(hall, "the person has a town hall");

            if (!this.trained && tick == QUEUE_TRAIN_TICK) {
                sink.submit(person, orders.getTrainCommand(),
                            orders.getTrainCommand().create(this.game, hall, content.requireUnitType(WORKERS[person.getIndex()])));
                this.trained = true;
            }

            if (!this.cancelled && tick == QUEUE_CANCEL_TICK) {
                sink.submit(person, orders.getCancelCommand(), orders.getCancelCommand().create(this.game, hall, 0));
                this.cancelled = true;
            }

            if (this.session.runTick()) {
                this.tickHashes.add(this.game.computeStateHash());
            }
        }
    }

    private static void waitUntil(@NotNull BooleanSupplier condition, @NotNull Runnable round) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);

        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            round.run();
        }

        Assertions.assertTrue(condition.getAsBoolean(), "the machines did not get there in time");
    }

    private static void assertSameGame(@NotNull DemoGameScenario scenario, @NotNull EngineReplayFormat format, @NotNull GameSetup setup,
                                       @NotNull Machine first, @NotNull Machine second) throws IOException {
        byte[] firstReplay = first.recording.write();
        byte[] secondReplay = second.recording.write();

        Assertions.assertTrue(first.game.getOutcome().isGameOver(), "the game is decided");
        Assertions.assertEquals(first.tickHashes, second.tickHashes, "the same state hash after every tick");
        Assertions.assertEquals(first.game.getOutcome().getOutcome(first.game.getPlayer(DemoGames.FIRST_SLOT)),
                                second.game.getOutcome().getOutcome(second.game.getPlayer(DemoGames.FIRST_SLOT)));
        Assertions.assertArrayEquals(firstReplay, secondReplay, "both machines record the same replay");

        EngineReplay replay = format.read(firstReplay);
        DemoGameScenario.Outcome playedBack = scenario.playBack(format.readPlayback(firstReplay));

        Assertions.assertEquals(PERSON_COUNT, replay.getCommandCount(), "the scout orders of both people");
        Assertions.assertEquals(first.tickHashes, playedBack.getTickHashes(), "the replay plays the game back");
        assertOrdersChangeTheGame(scenario, setup, first, second);
    }

    /**
     * Asserts that each person's scout order ran on both machines at the same tick within the turn latency after it was submitted, and
     * that the game leaves the same game without the orders exactly at the first of those ticks.
     */
    private static void assertOrdersChangeTheGame(@NotNull DemoGameScenario scenario, @NotNull GameSetup setup,
                                                  @NotNull Machine first, @NotNull Machine second) {
        TurnSchedule schedule = DemoNetworkSettings.ANY_PORTS.getSchedule();
        long latestTick = ORDER_TICK + (long) schedule.getTicksPerTurn() * (schedule.getLatencyTurns() + 1);
        List<Long> withoutOrders = scenario.play(setup, List.of(), null).getTickHashes();
        long firstOrderTick = Long.MAX_VALUE;

        Assertions.assertArrayEquals(first.scoutTicks, second.scoutTicks, "each scout order runs at the same tick on both machines");

        for (long tick : first.scoutTicks) {
            Assertions.assertTrue(tick > ORDER_TICK && tick <= latestTick, "a scout order ran at tick " + tick);

            firstOrderTick = Math.min(firstOrderTick, tick);
        }

        int firstDifference = 0;

        while (firstDifference < first.tickHashes.size() && firstDifference < withoutOrders.size() &&
               first.tickHashes.get(firstDifference).equals(withoutOrders.get(firstDifference))) {
            firstDifference++;
        }

        Assertions.assertEquals(firstOrderTick, firstDifference + 1L, "the game without the orders differs from the tick of the first order on");
    }

    /**
     * Opens a Beacon.Link client behind an emulated NAT of the scenario and waits until it registers at the node.
     */
    private static @NotNull BeaconLinkClient openLinkClient(@NotNull ClientScenario link, @NotNull PeerSocket node, @NotNull NatType type,
                                                            @NotNull ModIdentity identity) throws IOException {
        BeaconLinkClient client = link.openClient(ParticipantIdentity.of(identity), List.of(ClientScenario.listed(node)),
                                                  link.openNat(type).openEndpoint());

        link.await(() -> client.getObservedAddress() != null, "the client registers");

        return client;
    }

    /**
     * Searches the rooms of the demo with a client until a search finds one.
     */
    private static @NotNull FoundRoom<LinkParticipant> findLinkRoom(@NotNull ClientScenario link, @NotNull BeaconLinkClient client) throws IOException {
        List<FoundRoom<LinkParticipant>> found = new ArrayList<>();
        LinkRoomSearch[] search = {client.searchRooms()};

        link.advanceUntil(() -> {
            if (search[0].isComplete() && !search[0].getRooms().isEmpty()) {
                found.add(search[0].getRooms().getFirst());
            } else if (search[0].isComplete()) {
                search[0] = client.searchRooms();
            }

            return !found.isEmpty();
        }, LINK_MILLIS, LINK_STEP_MILLIS, "a search finds the room");

        return found.getFirst();
    }

    /**
     * Plays a demo network game over Beacon.Link through emulated NATs: the host publishes the room, every joiner finds it and joins it (the
     * first joiner plays the second slot, a later one observes), all of them reach the map, readiness and the channels to each other, the host
     * starts, and every machine plays the game to its end and leaves it.
     */
    private static void playOverBeaconLink(@NotNull NatType hostType, @NotNull NatType @NotNull [] joinerTypes, boolean relayExpected) throws IOException,
                                                                                                                                              ManifestException {
        try (DemoGameScenario scenario = new DemoGameScenario();
             ClientScenario link = new ClientScenario()) {
            DemoGames games = scenario.getGames();
            DemoOrders orders = scenario.getContent().getOrders();
            ModIdentity identity = DemoGameScenario.createIdentity();
            MapReference map = scenario.getMaps().requireReference(DemoMaps.ASHEN_FORD);
            EngineReplayFormat format = new EngineReplayFormat(identity, orders.getCommands(), scenario.getContent().createSetupCodec());
            NetworkClock lobbyClock = link.getClock()::getEpochMillis;
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            BeaconLinkClient hostClient = openLinkClient(link, node, hostType, identity);
            List<DemoLobby<LinkParticipant>> rooms = new ArrayList<>();

            try {
                rooms.add(DemoLobby.host(hostClient, identity, games, "host", DemoLobby.createRoomName("host"), map,
                                         joinerTypes.length + 1, DemoNetworkSettings.DEFAULT_TURN_RATE, "", format, lobbyClock,
                                         new DirectWorkService().getRoot()));

                ClientScenario.PollAction pollRooms = () -> {
                    for (DemoLobby<LinkParticipant> room : rooms) {
                        room.poll();
                    }
                };

                link.addPollAction(pollRooms);

                for (NatType joinerType : joinerTypes) {
                    BeaconLinkClient joinerClient = openLinkClient(link, node, joinerType, identity);
                    DemoLobby<LinkParticipant> joiner = DemoLobby.join(joinerClient, findLinkRoom(link, joinerClient), identity, games,
                                                                       "joiner " + rooms.size(), "", format, lobbyClock,
                                                                       new DirectWorkService().getRoot());

                    rooms.add(joiner);

                    link.advanceUntil(() -> {
                        RoomMember local = joiner.getLobby().getLocalMember();

                        return local != null && local.getMapState() == LobbyMapState.PRESENT;
                    }, LINK_MILLIS, LINK_STEP_MILLIS, "the joiner has the map");
                }

                DemoLobby<LinkParticipant> host = rooms.getFirst();
                DemoLobby<LinkParticipant> firstJoiner = rooms.get(1);

                firstJoiner.getLobby().request(RoomChange.faction(requireSlot(firstJoiner, DemoGames.SECOND_SLOT), scenario.getContent().getCindermaw()));
                host.getLobby().request(RoomChange.faction(requireSlot(host, DemoGames.FIRST_SLOT), scenario.getContent().getDawnhold()));

                for (DemoLobby<LinkParticipant> room : rooms) {
                    room.getLobby().request(RoomChange.ready(true));
                }

                link.advanceUntil(host::isReadyToStart, LINK_MILLIS, LINK_STEP_MILLIS, "every member is ready and connected");

                List<NetworkGameStart<LinkParticipant>> starts = new ArrayList<>(List.of(host.start(ControllerKind.COMPUTER, SEED)));

                link.advanceUntil(() -> rooms.stream().allMatch(room -> room.getLobby().getLobbyState() == LobbyState.STARTED),
                                  LINK_MILLIS, LINK_STEP_MILLIS, "the start reaches every member");

                link.removePollAction(pollRooms);

                for (DemoLobby<LinkParticipant> joiner : rooms.subList(1, rooms.size())) {
                    NetworkGameStart<LinkParticipant> start = joiner.getLobby().getStart();

                    Assertions.assertNotNull(start);
                    Assertions.assertEquals(rooms.size(), start.getRoutes().size());

                    starts.add(start);
                }

                List<Machine> machines = new ArrayList<>();

                for (DemoLobby<LinkParticipant> room : rooms) {
                    machines.add(Machine.of(room));
                }

                long gameStart = System.nanoTime();
                long protocolStart = link.getClock().getEpochMillis();

                waitUntil(() -> machines.stream().allMatch(Machine::isDone), () -> {
                    for (int index = 0; index < machines.size(); index++) {
                        machines.get(index).step(games, orders, rooms.get(index));
                    }

                    // Advances the protocol clock with real time while the game runs.
                    long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - gameStart);

                    link.getClock().advance(protocolStart + elapsed - link.getClock().getEpochMillis());
                    pollLink(link);
                });

                for (DemoLobby<LinkParticipant> room : rooms) {
                    room.getNetworkGame().leave();
                }

                waitUntil(() -> rooms.stream().allMatch(room -> room.getNetworkGame().isDepartureComplete()), () -> {
                    long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - gameStart);

                    link.getClock().advance(Math.max(0L, protocolStart + elapsed - link.getClock().getEpochMillis()));

                    for (DemoLobby<LinkParticipant> room : rooms) {
                        pollRoom(room);
                    }

                    pollLink(link);
                });

                for (DemoLobby<LinkParticipant> room : rooms) {
                    Assertions.assertEquals(0, getMismatchCount(room));
                }

                assertSameGame(scenario, format, starts.getFirst().getSetup(), machines.get(0), machines.get(1));

                for (Machine observer : machines.subList(PERSON_COUNT, machines.size())) {
                    Assertions.assertNull(observer.session.getLocalPlayer(), "a later joiner observes");
                    Assertions.assertEquals(machines.getFirst().tickHashes, observer.tickHashes, "the observer runs the same game");
                    Assertions.assertArrayEquals(machines.getFirst().recording.write(), observer.recording.write(),
                                                 "the observer records the same replay");
                }

                Assertions.assertEquals(relayExpected, hostClient.getRelayedCount() > 0, "the host relays for a pair without a direct path");
            } finally {
                for (DemoLobby<LinkParticipant> room : rooms) {
                    room.close();
                }
            }
        }
    }

    /**
     * Answers the other machines of a room's network game between ticks, for example after leaving.
     */
    private static void pollRoom(@NotNull DemoLobby<?> room) {
        try {
            room.getNetworkGame().poll();
        } catch (IOException exception) {
            Assertions.fail(exception);
        }
    }

    private static @NotNull RoomSlot requireSlot(@NotNull DemoLobby<?> room, int index) {
        RoomState state = room.getLobby().getRoom();
        RoomSlot slot = state == null ? null : state.findSlot(index);

        Assertions.assertNotNull(slot, "the room has the slot");

        return slot;
    }

    private static int getMismatchCount(@NotNull DemoLobby<?> room) {
        NetworkSession session = room.getNetworkGame().getNetworkSession();

        Assertions.assertNotNull(session, "the room's game started");

        return session.getHashExchange().getDesyncMonitor().getMismatchCount();
    }

    private static void pollLink(@NotNull ClientScenario link) {
        try {
            link.pollAll();
        } catch (IOException exception) {
            Assertions.fail(exception);
        }
    }


    @Test
    void two_machines_over_the_in_memory_network_play_the_same_game_and_record_the_same_replay() throws IOException, ManifestException {
        try (DemoGameScenario scenario = new DemoGameScenario()) {
            DemoGames games = scenario.getGames();
            MapReference map = scenario.getMaps().requireReference(DemoMaps.ASHEN_FORD);
            EngineReplayFormat format = new EngineReplayFormat(DemoGameScenario.createIdentity(), scenario.getContent().getOrders().getCommands(),
                                                               scenario.getContent().createSetupCodec());
            DemoOrders orders = scenario.getContent().getOrders();
            List<LockstepPeer> peers = List.of(new LockstepPeer(0), new LockstepPeer(1));
            RoomState room = DemoLobby.createRoom(map, PERSON_COUNT, DemoNetworkSettings.DEFAULT_TURN_RATE)
                                      .withJoined(new RoomMember(peers.get(0), "first"))
                                      .withJoined(new RoomMember(peers.get(1), "second"));
            GameSetup setup = games.createNetworkSetup(room, ControllerKind.COMPUTER, SEED);
            InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(peers);
            List<Machine> machines = new ArrayList<>();

            for (LockstepPeer peer : peers) {
                Game game = games.createGame(setup);
                List<Player> peerPlayers = List.of(game.getPlayer(DemoGames.FIRST_SLOT), game.getPlayer(DemoGames.SECOND_SLOT));
                LockstepSession lockstep = new LockstepSession(game, network.getTransport(peer), scenario.getContent().getOrders().getCommands(),
                                                               SessionRoster.of(peers, peerPlayers, peer), DemoNetworkSettings.ANY_PORTS.getSchedule(),
                                                               null, null);
                GameSession session = SessionFactory.createNetwork(new DirectWorkService().getRoot(), lockstep,
                                                                   scenario.getContent().getOrders().getCommands(), peerPlayers.get(peer.getNumber()));
                GameRecording recording = format.createRecording(RecordingStart.of(game), CHECKPOINT_INTERVAL);

                session.getSimulation().setRecorder(recording);
                machines.add(new Machine(game, session, recording));
            }

            waitUntil(() -> machines.get(0).isDone() && machines.get(1).isDone(), () -> {
                machines.get(0).step(games, orders);
                machines.get(1).step(games, orders);
            });

            assertSameGame(scenario, format, setup, machines.get(0), machines.get(1));
        }
    }

    @Test
    void two_people_over_the_in_memory_network_train_and_cancel_a_worker_alike_on_both_machines() throws IOException, ManifestException {
        try (DemoGameScenario scenario = new DemoGameScenario()) {
            DemoGames games = scenario.getGames();
            DemoContent content = scenario.getContent();
            MapReference map = scenario.getMaps().requireReference(DemoMaps.ASHEN_FORD);
            EngineReplayFormat format = new EngineReplayFormat(DemoGameScenario.createIdentity(), content.getOrders().getCommands(),
                                                               content.createSetupCodec());
            List<LockstepPeer> peers = List.of(new LockstepPeer(0), new LockstepPeer(1));
            RoomState room = DemoLobby.createRoom(map, PERSON_COUNT, DemoNetworkSettings.DEFAULT_TURN_RATE)
                                      .withJoined(new RoomMember(peers.get(0), "first"))
                                      .withJoined(new RoomMember(peers.get(1), "second"));
            GameSetup setup = games.createNetworkSetup(room, ControllerKind.HUMAN, SEED);
            InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(peers);
            List<Machine> machines = new ArrayList<>();

            for (LockstepPeer peer : peers) {
                Game game = games.createGame(setup);
                List<Player> peerPlayers = List.of(game.getPlayer(DemoGames.FIRST_SLOT), game.getPlayer(DemoGames.SECOND_SLOT));
                LockstepSession lockstep = new LockstepSession(game, network.getTransport(peer), content.getOrders().getCommands(),
                                                               SessionRoster.of(peers, peerPlayers, peer), DemoNetworkSettings.ANY_PORTS.getSchedule(),
                                                               null, null);
                GameSession session = SessionFactory.createNetwork(new DirectWorkService().getRoot(), lockstep,
                                                                   content.getOrders().getCommands(), peerPlayers.get(peer.getNumber()));
                GameRecording recording = format.createRecording(RecordingStart.of(game), CHECKPOINT_INTERVAL);

                session.getSimulation().setRecorder(recording);
                machines.add(new Machine(game, session, recording));
            }

            waitUntil(() -> machines.stream().allMatch(machine -> machine.game.getClock().getGameTime() >= QUEUE_GAME_TICKS), () -> {
                machines.get(0).stepQueue(content);
                machines.get(1).stepQueue(content);
            });

            Machine first = machines.get(0);
            Machine second = machines.get(1);
            byte[] firstReplay = first.recording.write();
            EngineReplay replay = format.read(firstReplay);

            Assertions.assertEquals(first.tickHashes, second.tickHashes, "the same state hash after every tick");
            Assertions.assertArrayEquals(firstReplay, second.recording.write(), "both machines record the same replay");
            Assertions.assertEquals(QUEUE_COMMANDS_PER_PERSON * PERSON_COUNT, replay.getCommandCount(),
                                    "the training and cancel commands of both people");
            Assertions.assertEquals(first.tickHashes, scenario.playBack(format.readPlayback(firstReplay)).getTickHashes(),
                                    "the replay plays the game back");

            for (Machine machine : machines) {
                for (int slot = 0; slot < PERSON_COUNT; slot++) {
                    Player player = machine.game.getPlayer(slot);
                    Unit hall = DemoGameScenario.findUnit(machine.game, player, TOWN_HALLS[slot]);
                    int workers = machine.game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player,
                                                                                              content.requireUnitType(WORKERS[slot]));

                    Assertions.assertNotNull(hall);
                    Assertions.assertEquals(0, machine.game.getSystem(ProductionSystem.KEY).getQueueLength(hall), "the queue is empty");
                    Assertions.assertEquals(DemoRules.START_GOLD, machine.game.getSystem(EconomySystem.KEY).getAmount(player, content.getGold()),
                                            "the gold is back");
                    Assertions.assertEquals(START_WORKERS, workers, "no worker is made");
                }
            }
        }
    }

    @Test
    void two_machines_over_udp_loopback_start_from_the_lobby_and_play_the_same_game_to_its_end() throws IOException, ManifestException {
        try (DemoGameScenario scenario = new DemoGameScenario()) {
            DemoGames games = scenario.getGames();
            DemoNetworkSettings settings = DemoNetworkSettings.ANY_PORTS;
            DemoOrders orders = scenario.getContent().getOrders();
            ModIdentity identity = DemoGameScenario.createIdentity();
            MapReference map = scenario.getMaps().requireReference(DemoMaps.ASHEN_FORD);
            EngineReplayFormat format = new EngineReplayFormat(identity, scenario.getContent().getOrders().getCommands(),
                                                               scenario.getContent().createSetupCodec());

            try (DemoLobby<InetSocketAddress> host = DemoLobby.host(settings, identity, games, "host", DemoLobby.createRoomName("host"), map,
                                                                    format, NetworkClock.SYSTEM, new DirectWorkService().getRoot());
                 DemoLobby<InetSocketAddress> joiner = DemoLobby.join(settings, identity, games, "joiner",
                                                                      host.getNetwork().getLocalAddress(), format, NetworkClock.SYSTEM,
                                                                      new DirectWorkService().getRoot())) {
                Runnable poll = () -> {
                    try {
                        host.poll();
                        joiner.poll();
                    } catch (IOException exception) {
                        Assertions.fail(exception);
                    }
                };

                waitUntil(() -> {
                    RoomMember local = joiner.getLobby().getLocalMember();

                    return local != null && local.getMapState() == LobbyMapState.PRESENT;
                }, poll);

                joiner.getLobby().request(RoomChange.faction(requireSlot(joiner, DemoGames.SECOND_SLOT), scenario.getContent().getCindermaw()));
                joiner.getLobby().request(RoomChange.ready(true));
                host.getLobby().request(RoomChange.faction(requireSlot(host, DemoGames.FIRST_SLOT), scenario.getContent().getDawnhold()));
                host.getLobby().request(RoomChange.ready(true));
                waitUntil(host::isReadyToStart, poll);

                NetworkGameStart<InetSocketAddress> hostStart = host.start(ControllerKind.COMPUTER, SEED);

                waitUntil(() -> joiner.getLobby().getLobbyState() == LobbyState.STARTED, poll);

                NetworkGameStart<InetSocketAddress> joinerStart = joiner.getLobby().getStart();

                Assertions.assertNotNull(joinerStart);
                Assertions.assertSame(scenario.getContent().getCindermaw(),
                                      joinerStart.getSetup().getPlayers().get(DemoGames.SECOND_SLOT).getFaction(), "the joiner's faction choice");

                Machine first = Machine.of(host);
                Machine second = Machine.of(joiner);

                waitUntil(() -> first.isDone() && second.isDone(), () -> {
                    first.step(games, orders, host);
                    second.step(games, orders, joiner);
                });

                host.getNetworkGame().leave();
                joiner.getNetworkGame().leave();
                waitUntil(() -> host.getNetworkGame().isDepartureComplete() && joiner.getNetworkGame().isDepartureComplete(), () -> {
                    pollRoom(host);
                    pollRoom(joiner);
                });

                Assertions.assertEquals(0, getMismatchCount(host));
                Assertions.assertEquals(0, getMismatchCount(joiner));
                assertSameGame(scenario, format, hostStart.getSetup(), first, second);
            }
        }
    }

    @Test
    void two_machines_over_beacon_link_behind_nats_start_from_the_room_and_play_the_same_game_to_its_end() throws IOException,
                                                                                                                  ManifestException {
        playOverBeaconLink(NatType.PORT_RESTRICTED, new NatType[]{NatType.ADDRESS_RESTRICTED}, false);
    }

    @Test
    void three_machines_over_beacon_link_play_the_same_game_with_the_symmetric_pair_through_the_host() throws IOException, ManifestException {
        playOverBeaconLink(NatType.FULL_CONE, new NatType[]{NatType.SYMMETRIC, NatType.SYMMETRIC}, true);
    }
}
