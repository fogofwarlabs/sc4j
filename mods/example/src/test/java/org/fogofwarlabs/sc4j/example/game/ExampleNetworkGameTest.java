package org.fogofwarlabs.sc4j.example.game;

import org.fogofwarlabs.sc4j.base.work.WorkService;
import org.fogofwarlabs.sc4j.base.work.WorkSettings;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.content.type.Faction;
import org.fogofwarlabs.sc4j.engine.entity.Unit;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lockstep.TurnSchedule;
import org.fogofwarlabs.sc4j.engine.map.StartLocation;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.engine.mod.room.ModRoomRules;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.net.room.NetworkGameSettings;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSessionFactory;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommandType;
import org.fogofwarlabs.sc4j.engine.order.OrderTarget;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.rules.StandardOrder;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.NetworkSession;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.simulation.CompositeTickInputs;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.SimulationState;
import org.fogofwarlabs.sc4j.example.map.ExampleMaps;
import org.fogofwarlabs.sc4j.example.order.ExampleOrders;
import org.fogofwarlabs.sc4j.example.order.SetTickRateCommandType;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.LanRoomNetwork;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Tests a network game of two people over UDP on 127.0.0.1 from a room of the example's room rules: the guest finds the host's published room
 * with its turn rate, joins it, and both pick a faction; the host's tick rate command of the example and the guest's worker order run at the same
 * tick on both machines, which keep the same state hash after every tick, see no desync and record the same replay, which plays back to the same
 * state hashes. Both machines go back once to a state they saved while the commands were in transit.
 */
final class ExampleNetworkGameTest {
    private static final long SEED = 20261218L;
    private static final int TURN_RATE = 5;
    private static final int TICKS = 400;

    private static final int ORDER_TICK = 120;
    private static final int CHANGED_TICK_MILLIS = 25;
    private static final int NOT_CHANGED = -1;

    private static final int SAVE_TICK = ORDER_TICK + 1;
    private static final int RESTORE_TICK = 250;

    private static final int HOST_SLOT = 0;
    private static final int GUEST_SLOT = 1;
    private static final int NEUTRAL_SLOT = 2;
    private static final int PERSON_COUNT = 2;

    private static final @NotNull String ROOM_NAME = "duel";
    private static final @NotNull String NO_PASSWORD = "";
    private static final long WAIT_SECONDS = 60L;

    /**
     * Holds one machine of the game: its room, game session and recording, the state hash after every tick it ran and the tick at which the
     * tick rate changed.
     */
    private static final class Machine {
        /**
         * Creates the machine of a room's started network game.
         */
        private static @NotNull Machine of(@NotNull RoomSession<?> room) {
            Game game = room.getNetworkGame().findGame();
            GameSession session = room.getNetworkGame().findSession();
            GameRecording recording = room.findRecording();

            Assertions.assertNotNull(game, "the room's game started");
            Assertions.assertNotNull(session, "the room's game started");
            Assertions.assertNotNull(recording, "the room records its game");

            return new Machine(room, game, session, recording);
        }


        private final @NotNull RoomSession<?> room;
        private final @NotNull Game game;
        private final @NotNull GameSession session;
        private final @NotNull GameRecording recording;

        private final @NotNull List<@NotNull Long> tickHashes;

        private int changeTick;
        private boolean ordered;

        private Machine(@NotNull RoomSession<?> room, @NotNull Game game, @NotNull GameSession session, @NotNull GameRecording recording) {
            this.room      = room;
            this.game      = game;
            this.session   = session;
            this.recording = recording;

            this.tickHashes = new ArrayList<>();

            this.changeTick = NOT_CHANGED;
            this.ordered    = false;
        }

        /**
         * Runs the next tick up to an end tick if every machine is ready and its turns arrived; the person submits its command once at the order
         * tick.
         */
        private void step(@NotNull ExampleOrders orders, @NotNull StartLocation hostStart, int endTick) {
            if (this.hasReached(endTick)) {
                pollRoom(this.room);

                return;
            }

            this.order(orders, hostStart);

            if (this.room.runTick()) {
                this.tickHashes.add(this.session.getSimulation().computeTickHash());

                if (this.changeTick == NOT_CHANGED && this.game.getClock().getTickRate().getMillis() == CHANGED_TICK_MILLIS) {
                    this.changeTick = this.game.getClock().getGameTime();
                }
            }
        }

        /**
         * Submits the local person's command at the order tick: the host changes the tick rate, the guest sends its first worker to the
         * host's start location.
         */
        private void order(@NotNull ExampleOrders orders, @NotNull StartLocation hostStart) {
            Player person = this.session.findLocalPlayer();
            CommandSink sink = this.session.findCommandSink();

            if (this.ordered || person == null || sink == null || this.game.getClock().getGameTime() != ORDER_TICK) {
                return;
            }

            if (person.getIndex() == HOST_SLOT) {
                SetTickRateCommandType command = orders.getTickRateCommand();

                sink.submit(person, command, command.create(CHANGED_TICK_MILLIS));
            } else {
                IssueOrderCommandType command = orders.getStandardCommands().getOrderCommand();
                Unit worker = ExampleGameScenario.findUnit(this.game, person, "north-worker");

                Assertions.assertNotNull(worker, "the guest plays the north and has a worker");

                sink.submit(person, command, command.create(this.game, worker, orders.getStandardOrders().getType(StandardOrder.MOVE),
                                                            OrderTarget.ofPoint(hostStart.getX(), hostStart.getY()), false));
            }

            this.ordered = true;
        }

        /**
         * Goes back to a state; the state hashes of the dropped ticks are removed.
         */
        private void restore(@NotNull SimulationState state) {
            state.restore();

            this.tickHashes.subList(state.getTick(), this.tickHashes.size()).clear();
            this.changeTick = NOT_CHANGED;
        }

        private boolean hasReached(int tick) {
            return this.game.getClock().getGameTime() >= tick;
        }

        private int getDesyncCount() {
            NetworkSession network = this.room.getNetworkGame().findNetworkSession();

            Assertions.assertNotNull(network, "the room's game started");

            return network.getHashExchange().getDesyncMonitor().getDesyncCount();
        }
    }

    private static void waitUntil(@NotNull BooleanSupplier condition, @NotNull Runnable round) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);

        while (!condition.getAsBoolean()) {
            Assertions.assertTrue(System.nanoTime() < deadline, "the machines did not get there in time");

            round.run();
        }
    }

    private static void runTo(@NotNull Machine first, @NotNull Machine second, @NotNull ExampleOrders orders, @NotNull StartLocation hostStart,
                              int endTick) {
        waitUntil(() -> first.hasReached(endTick) && second.hasReached(endTick), () -> {
            first.step(orders, hostStart, endTick);
            second.step(orders, hostStart, endTick);
        });
    }

    private static void pollRoom(@NotNull RoomSession<?> room) {
        try {
            room.poll();
        } catch (IOException exception) {
            Assertions.fail(exception);
        }
    }

    private static @NotNull RoomSlot requireSlot(@NotNull RoomSession<?> room, int index) {
        RoomState state = room.getLobby().findRoom();
        RoomSlot slot = state == null ? null : state.findSlot(index);

        Assertions.assertNotNull(slot, "the room has the slot");

        return slot;
    }

    private static @NotNull StartLocation requireStart(@NotNull ExampleGameScenario scenario, @NotNull MapReference map, int slotIndex) {
        for (StartLocation location : scenario.getMaps().require(map).getStartLocations()) {
            if (location.getSlotIndex() == slotIndex) {
                return location;
            }
        }

        return Assertions.fail("the map has a start location of the slot");
    }

    /**
     * Hosts a room at a free port of this machine and publishes it.
     */
    private static @NotNull RoomSession<NetworkAddress> hostPublishedRoom(@NotNull RoomSessionFactory factory, @NotNull ModIdentity identity,
                                                                          @NotNull ModRoomRules rules, @NotNull RoomState room) throws IOException {
        try (LanRoomNetwork rooms = new LanRoomNetwork(identity, NetworkAddress.ofLoopback(NetworkAddress.ANY_PORT))) {
            return factory.host(rooms, rules, room, "host", NO_PASSWORD, ROOM_NAME);
        }
    }

    /**
     * Searches the rooms at the host's address, checks the turn rate of the room it finds and joins it.
     */
    private static @NotNull RoomSession<NetworkAddress> joinPublishedRoom(@NotNull RoomSessionFactory factory, @NotNull ModIdentity identity,
                                                                          @NotNull NetworkGameSettings settings,
                                                                          @NotNull RoomSession<NetworkAddress> host) throws IOException {
        try (LanRoomNetwork rooms = new LanRoomNetwork(identity, host.getNetwork().getLocalAddress())) {
            waitUntil(rooms::update, () -> pollRoom(host));

            Assertions.assertFalse(rooms.isSearchFailed());
            Assertions.assertEquals(1, rooms.getRooms().size(), "the guest finds the host's room");

            FoundRoom<NetworkAddress> found = rooms.getRooms().getFirst();

            Assertions.assertEquals(ROOM_NAME, found.getDescription().getRoomName());
            Assertions.assertEquals(TURN_RATE, settings.readTurnRate(found.getDescription()), "the published room carries its turn rate");

            return factory.join(rooms, found, NO_PASSWORD, "guest");
        }
    }

    /**
     * Plays a game of a setup without any person's commands for the test's ticks.
     *
     * @return the state hash after every tick
     */
    private static @NotNull List<@NotNull Long> playWithoutCommands(@NotNull ExampleGameScenario scenario, @NotNull GameSetup setup) {
        Simulation simulation = new Simulation(scenario.getGames().createGame(setup), new CompositeTickInputs(List.of()));
        List<Long> tickHashes = new ArrayList<>();

        while (tickHashes.size() < TICKS) {
            simulation.tick();
            tickHashes.add(simulation.computeTickHash());
        }

        return tickHashes;
    }

    private static void assertStartSetup(@NotNull GameSetup setup, @NotNull Faction hostFaction, @NotNull Faction guestFaction) {
        List<PlayerSlot> players = setup.getPlayers();

        Assertions.assertEquals(NEUTRAL_SLOT + 1, players.size(), "both people and the map's neutral slot");
        Assertions.assertEquals(ControllerKind.HUMAN, players.get(HOST_SLOT).getControllerKind());
        Assertions.assertSame(hostFaction, players.get(HOST_SLOT).findFaction(), "the host's faction choice");
        Assertions.assertEquals(ControllerKind.HUMAN, players.get(GUEST_SLOT).getControllerKind());
        Assertions.assertSame(guestFaction, players.get(GUEST_SLOT).findFaction(), "the guest's faction choice");
        Assertions.assertEquals(ControllerKind.NEUTRAL, players.get(NEUTRAL_SLOT).getControllerKind());
    }


    @Test
    void two_people_play_a_turn_based_game_from_a_published_room_with_the_example_tick_rate_command() throws IOException, ManifestException {
        try (ExampleGameScenario scenario = new ExampleGameScenario();
             WorkService work = WorkService.create(WorkSettings.createDefault())) {
            ExampleGames games = scenario.getGames();
            ExampleOrders orders = scenario.getContent().getOrders();
            ModIdentity identity = ExampleGameScenario.createIdentity();
            EngineReplayFormat format = new EngineReplayFormat(identity, orders.getCommands(), scenario.getContent().createSetupCodec());
            NetworkGameSettings settings = new NetworkGameSettings(scenario.getDefinition().getTickRate());
            SessionRules sessionRules = settings.createTurnBasedRules(TURN_RATE);
            RoomSessionFactory factory = new RoomSessionFactory(work.getRoot(), NetworkClock.SYSTEM, identity, games, settings, format);
            ModRoomRules rules = games.createRoomRules(settings);
            MapReference map = scenario.getMaps().requireReference(ExampleMaps.CROSSING);
            RoomState room = rules.createRoom(map, PERSON_COUNT, sessionRules);
            Faction north = scenario.getContent().getFactions().get(0);
            Faction south = scenario.getContent().getFactions().get(1);

            try (RoomSession<NetworkAddress> host = hostPublishedRoom(factory, identity, rules, room);
                 RoomSession<NetworkAddress> guest = joinPublishedRoom(factory, identity, settings, host)) {
                Runnable poll = () -> {
                    pollRoom(host);
                    pollRoom(guest);
                };

                waitUntil(() -> {
                    RoomMember local = guest.getLobby().findLocalMember();

                    return local != null && local.getMapState() == LobbyMapState.PRESENT;
                }, poll);

                host.getLobby().request(RoomChange.faction(requireSlot(host, HOST_SLOT), south));
                host.getLobby().request(RoomChange.ready(true));
                guest.getLobby().request(RoomChange.faction(requireSlot(guest, GUEST_SLOT), north));
                guest.getLobby().request(RoomChange.ready(true));
                waitUntil(host::isReadyToStart, poll);

                NetworkGameStart<NetworkAddress> start = host.start(SEED);

                waitUntil(() -> guest.getLobby().getLobbyState() == LobbyState.STARTED, poll);

                NetworkGameStart<NetworkAddress> guestStart = guest.getLobby().findStart();

                Assertions.assertNotNull(guestStart);
                assertStartSetup(start.getSetup(), south, north);
                assertStartSetup(guestStart.getSetup(), south, north);

                Machine first = Machine.of(host);
                Machine second = Machine.of(guest);
                StartLocation hostStart = requireStart(scenario, map, HOST_SLOT);

                host.reportReady();
                guest.reportReady();
                runTo(first, second, orders, hostStart, SAVE_TICK);

                SimulationState firstState = first.session.getDriver().saveState();
                SimulationState secondState = second.session.getDriver().saveState();

                runTo(first, second, orders, hostStart, RESTORE_TICK);

                List<Long> droppedHashes = List.copyOf(first.tickHashes);

                first.restore(firstState);
                second.restore(secondState);
                runTo(first, second, orders, hostStart, TICKS);

                Assertions.assertEquals(droppedHashes, first.tickHashes.subList(0, RESTORE_TICK), "the same ticks run again");

                host.getNetworkGame().leave();
                guest.getNetworkGame().leave();
                waitUntil(() -> host.getNetworkGame().isDepartureComplete() && guest.getNetworkGame().isDepartureComplete(), poll);

                TurnSchedule schedule = settings.createSchedule(TURN_RATE);
                int latestTick = ORDER_TICK + schedule.getTicksPerTurn() * (schedule.getLatencyTurns() + 1);
                byte[] replay = first.recording.write();
                List<Long> withoutCommands = playWithoutCommands(scenario, start.getSetup());
                int firstDifference = 0;

                while (firstDifference < TICKS && first.tickHashes.get(firstDifference).equals(withoutCommands.get(firstDifference))) {
                    firstDifference++;
                }

                Assertions.assertEquals(first.tickHashes, second.tickHashes, "the same state hash after every tick");
                Assertions.assertEquals(0, first.getDesyncCount());
                Assertions.assertEquals(0, second.getDesyncCount());
                Assertions.assertEquals(first.changeTick, second.changeTick, "the tick rate changes at the same tick on both machines");
                Assertions.assertTrue(first.changeTick > ORDER_TICK && first.changeTick <= latestTick, "the change ran at tick " + first.changeTick);
                Assertions.assertTrue(firstDifference >= ORDER_TICK && firstDifference < TICKS,
                                      "the commands change the game after their tick, from tick " + firstDifference);
                Assertions.assertArrayEquals(replay, second.recording.write(), "both machines record the same replay");
                Assertions.assertEquals(PERSON_COUNT, format.read(replay).getCommandCount(), "the commands of both people");
                Assertions.assertEquals(first.tickHashes, scenario.playBack(format.readPlayback(replay)).getTickHashes(),
                                        "the replay plays the game back");
            }
        }
    }
}
