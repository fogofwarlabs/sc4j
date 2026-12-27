package org.fogofwarlabs.sc4j.engine.mod.room;

import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkNetwork;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomDirectory;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.beaconlink.test.nat.NatType;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.content.definition.FactionProperties;
import org.fogofwarlabs.sc4j.engine.content.definition.PlayerProperties;
import org.fogofwarlabs.sc4j.engine.content.type.UnitType;
import org.fogofwarlabs.sc4j.engine.economy.EconomySystem;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.SkirmishScenario;
import org.fogofwarlabs.sc4j.engine.lockstep.InMemoryLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommand;
import org.fogofwarlabs.sc4j.engine.order.OrderSystem;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.production.CancelProductionCommand;
import org.fogofwarlabs.sc4j.engine.production.ProductionSystem;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplay;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.NetworkSession;
import org.fogofwarlabs.sc4j.engine.session.SessionFactory;
import org.fogofwarlabs.sc4j.engine.session.SessionRoster;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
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

/**
 * Tests two-player lockstep games of a mod's games over the engine's in-memory network, over UDP on 127.0.0.1 and over Beacon.Link on 127.0.0.1
 * behind emulated NATs (two players with a direct channel; two players and an observer, with the symmetric pair relayed by the host), started
 * from a room with the guest's faction choice: the machines play the same game to its end with the same state hash after every tick, the same
 * outcome and no desync, each person's scout order runs on every machine at the same tick and changes the game from that tick on, and every
 * machine records the same replay, which plays back with every checkpoint. Two people who train a worker and cancel it get the same state
 * hashes and replay on both machines, the gold back and no worker made.
 */
final class ModRoomLockstepTest {
    private static final long SEED = 20261108L;
    private static final int CHECKPOINT_INTERVAL = 100;

    private static final int ORDER_TICK = 240;
    private static final int PERSON_COUNT = 2;
    private static final long NOT_RUN = -1L;

    private static final int QUEUE_TRAIN_TICK = 120;
    private static final int QUEUE_CANCEL_TICK = 140;
    private static final int QUEUE_GAME_TICKS = 400;
    private static final int START_WORKERS = 4;
    /**
     * The commands each person submits in the queue game: one training and one cancel.
     */
    private static final int QUEUE_COMMANDS_PER_PERSON = 2;

    private static final @NotNull String LOOPBACK = "127.0.0.1";
    private static final int ANY_PORT = 0;

    /**
     * Holds one machine of a game in this JVM: its game session, the recording, the state hash after every tick it ran and, for the person of
     * each slot, the scout order and the tick at which this machine ran it.
     */
    private static final class Machine {
        /**
         * Creates the machine of a room's started network game.
         */
        private static @NotNull Machine of(@NotNull RoomSession<?> room) {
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
         * Runs the next tick of a room's network game if its turns arrived; the person sends a worker to scout once at the order tick.
         */
        private void step(@NotNull RoomGameScenario scenario, @NotNull RoomSession<?> room) {
            if (this.isDone()) {
                pollGame(room);

                return;
            }

            this.order(scenario);

            if (room.getNetworkGame().runTick()) {
                this.recordTick(scenario);
            }
        }

        private void step(@NotNull RoomGameScenario scenario) {
            if (this.isDone()) {
                return;
            }

            this.order(scenario);

            if (this.session.runTick()) {
                this.recordTick(scenario);
            }
        }

        /**
         * Creates the scout order of the person of each slot at the order tick, the same on every machine, and submits the local person's.
         */
        private void order(@NotNull RoomGameScenario scenario) {
            Player person = this.session.getLocalPlayer();
            CommandSink sink = this.session.getCommandSink();

            if (this.ordered || person == null || sink == null || this.game.getClock().getGameTime() != ORDER_TICK) {
                return;
            }

            for (int slot = 0; slot < PERSON_COUNT; slot++) {
                this.scoutOrders[slot] = scenario.createScoutOrder(this.game, this.game.getPlayer(slot));
            }

            IssueOrderCommand command = this.scoutOrders[person.getIndex()];

            Assertions.assertNotNull(command, "the person has a worker and the map another start location");

            sink.submit(person, scenario.getStandardCommands().getOrderCommand(), command);
            this.ordered = true;
        }

        /**
         * Records the state hash of the tick that ran and the tick at which each scout first runs its move order to the scout target.
         */
        private void recordTick(@NotNull RoomGameScenario scenario) {
            OrderSystem orders = this.game.getSystem(OrderSystem.KEY);

            this.tickHashes.add(this.game.computeStateHash());

            for (int slot = 0; slot < PERSON_COUNT; slot++) {
                IssueOrderCommand command = this.scoutOrders[slot];
                Unit scout = command == null ? null : this.game.getPool(Unit.KIND).resolve(command.getUnit());

                if (this.scoutTicks[slot] == NOT_RUN && scout != null && orders.getOrderType(scout) == scenario.getScenario().getMove() &&
                    orders.getOrderTargetX(scout) == command.getTargetX() && orders.getOrderTargetY(scout) == command.getTargetY()) {
                    this.scoutTicks[slot] = this.game.getClock().getGameTime();
                }
            }
        }

        private boolean isDone() {
            return this.game.getOutcome().isGameOver() || this.game.getClock().getGameTime() >= RoomGameScenario.TICK_LIMIT;
        }

        /**
         * Runs the next tick up to the queue game's last tick if its turns arrived; the person trains a worker at the town hall at the train
         * tick and cancels the front queue entry at the cancel tick.
         */
        private void stepQueue(@NotNull RoomGameScenario scenario) {
            Player person = this.session.getLocalPlayer();
            CommandSink sink = this.session.getCommandSink();
            int tick = this.game.getClock().getGameTime();

            if (tick >= QUEUE_GAME_TICKS || person == null || sink == null) {
                return;
            }

            UnitType townHall = RoomGameScenario.requireFactionType(this.game, person, FactionProperties.TOWN_HALL);
            Unit hall = RoomGameScenario.findUnit(this.game, person, townHall);
            UnitType worker = RoomGameScenario.requireFactionType(this.game, person, FactionProperties.WORKER);

            Assertions.assertNotNull(hall, "the person has a town hall");

            if (!this.trained && tick == QUEUE_TRAIN_TICK) {
                sink.submit(person, scenario.getStandardCommands().getTrainCommand(),
                            scenario.getStandardCommands().getTrainCommand().create(this.game, hall, worker));
                this.trained = true;
            }

            if (!this.cancelled && tick == QUEUE_CANCEL_TICK) {
                sink.submit(person, scenario.getStandardCommands().getCancelCommand(),
                            new CancelProductionCommand(this.game.getPool(Unit.KIND).createRef(hall), 0));
                this.cancelled = true;
            }

            if (this.session.runTick()) {
                this.tickHashes.add(this.game.computeStateHash());
            }
        }
    }

    private static void assertSameGame(@NotNull RoomGameScenario scenario, @NotNull GameSetup setup, @NotNull Machine first,
                                       @NotNull Machine second) throws IOException {
        EngineReplayFormat format = scenario.getReplayFormat();
        byte[] firstReplay = first.recording.write();
        byte[] secondReplay = second.recording.write();

        Assertions.assertTrue(first.game.getOutcome().isGameOver(), "the game is decided");
        Assertions.assertEquals(first.tickHashes, second.tickHashes, "the same state hash after every tick");
        Assertions.assertEquals(first.game.getOutcome().getOutcome(first.game.getPlayer(RoomGameScenario.FIRST_SLOT)),
                                second.game.getOutcome().getOutcome(second.game.getPlayer(RoomGameScenario.FIRST_SLOT)));
        Assertions.assertArrayEquals(firstReplay, secondReplay, "both machines record the same replay");

        EngineReplay replay = format.read(firstReplay);
        List<Long> playedBack = scenario.playBack(format.readPlayback(firstReplay));

        Assertions.assertEquals(PERSON_COUNT, replay.getCommandCount(), "the scout orders of both people");
        Assertions.assertEquals(first.tickHashes, playedBack, "the replay plays the game back");
        assertOrdersChangeTheGame(scenario, setup, first, second);
    }

    /**
     * Asserts that each person's scout order ran on both machines at the same tick within the turn latency after it was submitted, and
     * that the game leaves the same game without the orders exactly at the first of those ticks.
     */
    private static void assertOrdersChangeTheGame(@NotNull RoomGameScenario scenario, @NotNull GameSetup setup, @NotNull Machine first,
                                                  @NotNull Machine second) {
        TurnSchedule schedule = scenario.getSettings().createSchedule(scenario.getSettings().getDefaultTurnRate());
        long latestTick = ORDER_TICK + (long) schedule.getTicksPerTurn() * (schedule.getLatencyTurns() + 1);
        List<Long> withoutOrders = scenario.play(setup, List.of(), null);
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
     * Creates the two machines of a game over the in-memory network, each with its lockstep session at the default turn rate and its recording.
     */
    private static @NotNull List<@NotNull Machine> createMachines(@NotNull RoomGameScenario scenario, @NotNull List<@NotNull LockstepPeer> peers,
                                                                  @NotNull GameSetup setup) {
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(peers);
        TurnSchedule schedule = scenario.getSettings().createSchedule(scenario.getSettings().getDefaultTurnRate());
        List<Machine> machines = new ArrayList<>();

        for (LockstepPeer peer : peers) {
            Game game = scenario.createGame(setup);
            List<Player> peerPlayers = List.of(game.getPlayer(RoomGameScenario.FIRST_SLOT), game.getPlayer(RoomGameScenario.SECOND_SLOT));
            LockstepSession lockstep = new LockstepSession(game, network.getTransport(peer), scenario.getCommands(),
                                                           SessionRoster.of(peers, peerPlayers, peer), schedule, null, null);
            GameSession session = SessionFactory.createNetwork(new DirectWorkService().getRoot(), lockstep, scenario.getCommands(),
                                                               peerPlayers.get(peer.getNumber()));
            GameRecording recording = scenario.getReplayFormat().createRecording(RecordingStart.of(game), CHECKPOINT_INTERVAL);

            session.getSimulation().setRecorder(recording);
            machines.add(new Machine(game, session, recording));
        }

        return machines;
    }

    /**
     * Plays a network game over Beacon.Link through emulated NATs: the host publishes the room, every guest finds it and joins it (the first
     * guest plays the second slot, a later one observes), all of them reach the map, readiness and the channels to each other, the host
     * starts, and every machine plays the game to its end and leaves it.
     */
    private static void playOverBeaconLink(@NotNull NatType hostType, @NotNull NatType @NotNull [] joinerTypes,
                                           boolean relayExpected) throws IOException {
        RoomGameScenario scenario = new RoomGameScenario();

        scenario.getRoomRules().setMemberKind(ControllerKind.COMPUTER);

        try (ClientScenario link = new ClientScenario()) {
            NetworkClock lobbyClock = link.getClock()::getEpochMillis;
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            BeaconLinkClient hostClient = RoomGameScenario.openLinkClient(link, node, hostType, scenario.getIdentity());
            LinkNetwork hostNetwork = new LinkNetwork(hostClient);
            List<RoomSession<LinkParticipant>> rooms = new ArrayList<>();

            try {
                rooms.add(scenario.host(hostNetwork, new LinkRoomDirectory(hostNetwork), joinerTypes.length + 1, "host", scenario.getSettings(),
                                        lobbyClock));

                ClientScenario.PollAction pollRooms = () -> {
                    for (RoomSession<LinkParticipant> room : rooms) {
                        room.poll();
                    }
                };

                link.addPollAction(pollRooms);

                for (NatType joinerType : joinerTypes) {
                    BeaconLinkClient joinerClient = RoomGameScenario.openLinkClient(link, node, joinerType, scenario.getIdentity());
                    LinkNetwork joinerNetwork = new LinkNetwork(joinerClient);
                    RoomJoin<LinkParticipant> join = new LinkRoomDirectory(joinerNetwork).join(RoomGameScenario.findLinkRoom(link, joinerClient),
                                                                                               RoomGameScenario.NO_PASSWORD);
                    RoomSession<LinkParticipant> joiner = scenario.join(joinerNetwork, join, "joiner " + rooms.size(), scenario.getSettings(),
                                                                        lobbyClock);

                    rooms.add(joiner);

                    link.advanceUntil(() -> {
                        RoomMember local = joiner.getLobby().getLocalMember();

                        return local != null && local.getMapState() == LobbyMapState.PRESENT;
                    }, RoomGameScenario.LINK_MILLIS, RoomGameScenario.LINK_STEP_MILLIS, "the joiner has the map");
                }

                RoomSession<LinkParticipant> host = rooms.getFirst();
                RoomSession<LinkParticipant> firstJoiner = rooms.get(1);
                SkirmishScenario content = scenario.getScenario();

                firstJoiner.getLobby().request(RoomChange.faction(requireSlot(firstJoiner, RoomGameScenario.SECOND_SLOT), content.getWardens()));
                host.getLobby().request(RoomChange.faction(requireSlot(host, RoomGameScenario.FIRST_SLOT), content.getRaiders()));

                for (RoomSession<LinkParticipant> room : rooms) {
                    room.getLobby().request(RoomChange.ready(true));
                }

                link.advanceUntil(host::isReadyToStart, RoomGameScenario.LINK_MILLIS, RoomGameScenario.LINK_STEP_MILLIS,
                                  "every member is ready and connected");

                List<NetworkGameStart<LinkParticipant>> starts = new ArrayList<>(List.of(host.start(SEED)));

                link.advanceUntil(() -> rooms.stream().allMatch(room -> room.getLobby().getLobbyState() == LobbyState.STARTED),
                                  RoomGameScenario.LINK_MILLIS, RoomGameScenario.LINK_STEP_MILLIS, "the start reaches every member");

                link.removePollAction(pollRooms);

                for (RoomSession<LinkParticipant> joiner : rooms.subList(1, rooms.size())) {
                    NetworkGameStart<LinkParticipant> start = joiner.getLobby().getStart();

                    Assertions.assertNotNull(start);
                    Assertions.assertEquals(rooms.size(), start.getRoutes().size());

                    starts.add(start);
                }

                Assertions.assertSame(content.getWardens(),
                                      starts.getFirst().getSetup().getPlayers().get(RoomGameScenario.SECOND_SLOT).getFaction(),
                                      "the joiner's faction choice");

                List<Machine> machines = new ArrayList<>();

                for (RoomSession<LinkParticipant> room : rooms) {
                    machines.add(Machine.of(room));
                }

                long gameStart = System.nanoTime();
                long protocolStart = link.getClock().getEpochMillis();

                RoomGameScenario.waitUntil(() -> machines.stream().allMatch(Machine::isDone), () -> {
                    for (int index = 0; index < machines.size(); index++) {
                        machines.get(index).step(scenario, rooms.get(index));
                    }

                    // Advances the protocol clock with real time while the game runs.
                    long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - gameStart);

                    link.getClock().advance(protocolStart + elapsed - link.getClock().getEpochMillis());
                    RoomGameScenario.pollLink(link);
                });

                for (RoomSession<LinkParticipant> room : rooms) {
                    room.getNetworkGame().leave();
                }

                RoomGameScenario.waitUntil(() -> rooms.stream().allMatch(room -> room.getNetworkGame().isDepartureComplete()), () -> {
                    long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - gameStart);

                    link.getClock().advance(Math.max(0L, protocolStart + elapsed - link.getClock().getEpochMillis()));

                    for (RoomSession<LinkParticipant> room : rooms) {
                        pollGame(room);
                    }

                    RoomGameScenario.pollLink(link);
                });

                for (RoomSession<LinkParticipant> room : rooms) {
                    Assertions.assertEquals(0, getMismatchCount(room));
                }

                assertSameGame(scenario, starts.getFirst().getSetup(), machines.get(0), machines.get(1));

                for (Machine observer : machines.subList(PERSON_COUNT, machines.size())) {
                    Assertions.assertNull(observer.session.getLocalPlayer(), "a later joiner observes");
                    Assertions.assertEquals(machines.getFirst().tickHashes, observer.tickHashes, "the observer runs the same game");
                    Assertions.assertArrayEquals(machines.getFirst().recording.write(), observer.recording.write(),
                                                 "the observer records the same replay");
                }

                Assertions.assertEquals(relayExpected, hostClient.getRelayedCount() > 0, "the host relays for a pair without a direct path");
            } finally {
                for (RoomSession<LinkParticipant> room : rooms) {
                    room.close();
                }
            }
        }
    }

    /**
     * Answers the other machines of a room's network game between ticks, for example after leaving.
     */
    private static void pollGame(@NotNull RoomSession<?> room) {
        try {
            room.getNetworkGame().poll();
        } catch (IOException exception) {
            Assertions.fail(exception);
        }
    }

    private static @NotNull RoomSlot requireSlot(@NotNull RoomSession<?> room, int index) {
        RoomState state = room.getLobby().getRoom();
        RoomSlot slot = state == null ? null : state.findSlot(index);

        Assertions.assertNotNull(slot, "the room has the slot");

        return slot;
    }

    private static int getMismatchCount(@NotNull RoomSession<?> room) {
        NetworkSession session = room.getNetworkGame().getNetworkSession();

        Assertions.assertNotNull(session, "the room's game started");

        return session.getHashExchange().getDesyncMonitor().getMismatchCount();
    }


    @Test
    void two_machines_over_the_in_memory_network_play_the_same_game_and_record_the_same_replay() throws IOException {
        RoomGameScenario scenario = new RoomGameScenario();
        List<LockstepPeer> peers = List.of(new LockstepPeer(0), new LockstepPeer(1));
        GameSetup setup = scenario.createNetworkSetup(peers, ControllerKind.COMPUTER, SEED);
        List<Machine> machines = createMachines(scenario, peers, setup);

        RoomGameScenario.waitUntil(() -> machines.get(0).isDone() && machines.get(1).isDone(), () -> {
            machines.get(0).step(scenario);
            machines.get(1).step(scenario);
        });

        assertSameGame(scenario, setup, machines.get(0), machines.get(1));
    }

    @Test
    void two_people_over_the_in_memory_network_train_and_cancel_a_worker_alike_on_both_machines() throws IOException {
        RoomGameScenario scenario = new RoomGameScenario();
        EngineReplayFormat format = scenario.getReplayFormat();
        List<LockstepPeer> peers = List.of(new LockstepPeer(0), new LockstepPeer(1));
        GameSetup setup = scenario.createNetworkSetup(peers, ControllerKind.HUMAN, SEED);
        List<Machine> machines = createMachines(scenario, peers, setup);

        RoomGameScenario.waitUntil(() -> machines.stream().allMatch(machine -> machine.game.getClock().getGameTime() >= QUEUE_GAME_TICKS), () -> {
            machines.get(0).stepQueue(scenario);
            machines.get(1).stepQueue(scenario);
        });

        Machine first = machines.get(0);
        Machine second = machines.get(1);
        byte[] firstReplay = first.recording.write();
        EngineReplay replay = format.read(firstReplay);

        Assertions.assertEquals(first.tickHashes, second.tickHashes, "the same state hash after every tick");
        Assertions.assertArrayEquals(firstReplay, second.recording.write(), "both machines record the same replay");
        Assertions.assertEquals(QUEUE_COMMANDS_PER_PERSON * PERSON_COUNT, replay.getCommandCount(),
                                "the training and cancel commands of both people");
        Assertions.assertEquals(first.tickHashes, scenario.playBack(format.readPlayback(firstReplay)), "the replay plays the game back");

        for (Machine machine : machines) {
            for (int slot = 0; slot < PERSON_COUNT; slot++) {
                Player player = machine.game.getPlayer(slot);
                Unit hall = RoomGameScenario.findUnit(machine.game, player,
                                                      RoomGameScenario.requireFactionType(machine.game, player, FactionProperties.TOWN_HALL));
                UnitType worker = RoomGameScenario.requireFactionType(machine.game, player, FactionProperties.WORKER);
                int workers = machine.game.getContent().getPlayerTable(UnitType.KIND).get(PlayerProperties.UNIT_COUNT, player, worker);

                Assertions.assertNotNull(hall);
                Assertions.assertEquals(0, machine.game.getSystem(ProductionSystem.KEY).getQueueLength(hall), "the queue is empty");
                Assertions.assertEquals(SkirmishScenario.START_GOLD,
                                        machine.game.getSystem(EconomySystem.KEY).getAmount(player, scenario.getScenario().getGold()),
                                        "the gold is back");
                Assertions.assertEquals(START_WORKERS, workers, "no worker is made");
            }
        }
    }

    @Test
    void two_machines_over_udp_loopback_start_from_the_room_and_play_the_same_game_to_its_end() throws IOException {
        RoomGameScenario scenario = new RoomGameScenario();
        SkirmishScenario content = scenario.getScenario();

        scenario.getRoomRules().setMemberKind(ControllerKind.COMPUTER);

        try (RoomSession<InetSocketAddress> host = scenario.host(LanNetwork.open(new InetSocketAddress(LOOPBACK, ANY_PORT)), null,
                                                                 RoomGameScenario.PLAYER_COUNT, "host", scenario.getSettings(), NetworkClock.SYSTEM);
             RoomSession<InetSocketAddress> joiner = scenario.join(LanNetwork.open(new InetSocketAddress(LOOPBACK, ANY_PORT)),
                                                                   RoomJoin.direct(host.getNetwork().getLocalAddress(), RoomGameScenario.NO_PASSWORD),
                                                                   "joiner", scenario.getSettings(), NetworkClock.SYSTEM)) {
            Runnable poll = () -> {
                RoomGameScenario.pollRoom(host);
                RoomGameScenario.pollRoom(joiner);
            };

            RoomGameScenario.waitUntil(() -> {
                RoomMember local = joiner.getLobby().getLocalMember();

                return local != null && local.getMapState() == LobbyMapState.PRESENT;
            }, poll);

            joiner.getLobby().request(RoomChange.faction(requireSlot(joiner, RoomGameScenario.SECOND_SLOT), content.getWardens()));
            joiner.getLobby().request(RoomChange.ready(true));
            host.getLobby().request(RoomChange.faction(requireSlot(host, RoomGameScenario.FIRST_SLOT), content.getRaiders()));
            host.getLobby().request(RoomChange.ready(true));
            RoomGameScenario.waitUntil(host::isReadyToStart, poll);

            NetworkGameStart<InetSocketAddress> hostStart = host.start(SEED);

            RoomGameScenario.waitUntil(() -> joiner.getLobby().getLobbyState() == LobbyState.STARTED, poll);

            NetworkGameStart<InetSocketAddress> joinerStart = joiner.getLobby().getStart();

            Assertions.assertNotNull(joinerStart);
            Assertions.assertSame(content.getWardens(), joinerStart.getSetup().getPlayers().get(RoomGameScenario.SECOND_SLOT).getFaction(),
                                  "the joiner's faction choice");

            Machine first = Machine.of(host);
            Machine second = Machine.of(joiner);

            RoomGameScenario.waitUntil(() -> first.isDone() && second.isDone(), () -> {
                first.step(scenario, host);
                second.step(scenario, joiner);
            });

            host.getNetworkGame().leave();
            joiner.getNetworkGame().leave();
            RoomGameScenario.waitUntil(() -> host.getNetworkGame().isDepartureComplete() && joiner.getNetworkGame().isDepartureComplete(), () -> {
                pollGame(host);
                pollGame(joiner);
            });

            Assertions.assertEquals(0, getMismatchCount(host));
            Assertions.assertEquals(0, getMismatchCount(joiner));
            assertSameGame(scenario, hostStart.getSetup(), first, second);
        }
    }

    @Test
    void two_machines_over_beacon_link_behind_nats_start_from_the_room_and_play_the_same_game_to_its_end() throws IOException {
        playOverBeaconLink(NatType.PORT_RESTRICTED, new NatType[]{NatType.ADDRESS_RESTRICTED}, false);
    }

    @Test
    void three_machines_over_beacon_link_play_the_same_game_with_the_symmetric_pair_through_the_host() throws IOException {
        playOverBeaconLink(NatType.FULL_CONE, new NatType[]{NatType.SYMMETRIC, NatType.SYMMETRIC}, true);
    }
}
