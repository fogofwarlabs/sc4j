package org.fogofwarlabs.sc4j.engine.net.room;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.file.LocalFolder;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.engine.command.CommandRegistry;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lockstep.DepartureKind;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.map.MapTestResources;
import org.fogofwarlabs.sc4j.engine.map.storage.MapFolders;
import org.fogofwarlabs.sc4j.engine.net.game.PeerMessages;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.session.NetworkSession;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.LanRoomDirectory;
import org.fogofwarlabs.sc4j.net.discovery.LanRoomNetwork;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Tests the rooms of two machines over UDP on 127.0.0.1: a factory hosts a published room and joins it, a room that cannot be created closes
 * its network, the first tick waits on both machines until each reported it is ready, the paced ticks run only after that and within the
 * elapsed time, a machine that leaves before it is ready or does not report within the drop time stops holding the others, and during play a
 * chat line reaches every other machine and a whispered line the member of its name.
 */
final class RoomSessionTest {
    private static final long SEED = 20261206L;
    private static final long HOLD_MILLIS = 500L;
    private static final int TICK_COUNT = 30;
    private static final long STEP_MILLIS = 10L;
    private static final long WAIT_SECONDS = 120L;

    private static final int PLAYER_COUNT = 2;
    private static final int DIGEST_LENGTH = 32;

    private static final @NotNull String NO_PASSWORD = "";
    private static final @NotNull String ROOM_NAME = "Duel";
    private static final @NotNull String SAVE_FOLDER = "downloads";
    private static final @NotNull String EXTENSION = ".json";

    private static final long SHORT_OVERDUE_MILLIS = 250L;
    private static final long SHORT_DROP_MILLIS = 500L;
    private static final @NotNull TransportTimeouts SHORT_TIMEOUTS = new TransportTimeouts(
            TransportTimeouts.DEFAULT_RESEND_MILLIS, new WaitingTimes(SHORT_OVERDUE_MILLIS, 0L, SHORT_DROP_MILLIS)
    );

    /**
     * Gives the rooms the skirmish game of the lockstep scenario with its commands, the wire form of its setups and the maps of a folder.
     */
    private static final class ScenarioGames implements RoomGames {
        private final @NotNull LockstepGameScenario scenario;
        private final @NotNull GameSetupCodec setupCodec;
        private final @NotNull LobbyMaps lobbyMaps;

        private ScenarioGames(@NotNull LockstepGameScenario scenario, @NotNull Path folder) {
            this.scenario   = scenario;
            this.setupCodec = new GameSetupCodec(List.of(scenario.getScenario().getWardens(), scenario.getScenario().getRaiders()), List.of());
            this.lobbyMaps  = new FolderLobbyMaps(MapFolders.of(List.of(LocalFolder.of(folder)), SAVE_FOLDER), EXTENSION);
        }

        @Override
        public @NotNull Game createGame(@NotNull GameSetup setup) {
            try {
                return this.scenario.createGame(setup);
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        }

        @Override
        public @NotNull CommandRegistry<? extends CommandType<?>> getCommands() {
            return this.scenario.getCommands();
        }

        @Override
        public @NotNull GameSetupCodec getSetupCodec() {
            return this.setupCodec;
        }

        @Override
        public @NotNull LobbyMaps getLobbyMaps() {
            return this.lobbyMaps;
        }
    }

    /**
     * Holds the rules of the test rooms: the engine's defaults, with the members as computer players over the scenario's setup.
     */
    private static final class ScenarioRules extends StandardRoomRules {
        private final @NotNull LockstepGameScenario scenario;

        private ScenarioRules(@NotNull LockstepGameScenario scenario) {
            this.scenario = scenario;
        }

        @Override
        public @NotNull GameSetup createSetup(@NotNull RoomState room, long seed) {
            try {
                return room.createSetup(this.scenario.createSetup(seed), ControllerKind.COMPUTER);
            } catch (IOException exception) {
                throw Exceptions.newUncheckedIOException(exception);
            }
        }
    }

    /**
     * Holds the two started machines of a test.
     */
    private static final class Machines {
        private final @NotNull RoomSession<NetworkAddress> host;
        private final @NotNull RoomSession<NetworkAddress> joiner;

        private Machines(@NotNull RoomSession<NetworkAddress> host, @NotNull RoomSession<NetworkAddress> joiner) {
            this.host   = host;
            this.joiner = joiner;
        }

        private void poll() {
            pollRoom(this.host);
            pollRoom(this.joiner);
        }
    }

    /**
     * Runs a test on two machines whose game started.
     */
    @FunctionalInterface
    private interface StartedTest {
        void run(@NotNull Machines machines) throws IOException;
    }

    private static @NotNull LanNetwork openNetwork() throws IOException {
        return LanNetwork.open(NetworkAddress.ofLoopback(NetworkAddress.ANY_PORT));
    }

    private static @NotNull NetworkAddress findFreeAddress() throws IOException {
        try (LanNetwork network = openNetwork()) {
            return network.getLocalAddress();
        }
    }

    private static @NotNull SessionIdentity createIdentity() {
        return SessionIdentity.of("0.1", "duel", SemanticVersion.parse("1.0.0"), new byte[DIGEST_LENGTH], new byte[DIGEST_LENGTH]);
    }

    private static @NotNull NetworkGameSettings createSettings(@NotNull LockstepGameScenario scenario) throws IOException {
        return new NetworkGameSettings(scenario.createDefinition().build().getTickRate());
    }

    private static @NotNull RoomState createRoom(@NotNull MapReference map, @NotNull NetworkGameSettings settings) {
        return RoomState.create(map, List.of(RoomSlot.open(0, Team.NONE, 0), RoomSlot.open(1, Team.NONE, 1)), PLAYER_COUNT, GameOptions.DEFAULTS,
                                settings.createTurnBasedRules(settings.getDefaultTurnRate()));
    }

    private static @NotNull RoomSessionFactory createFactory(@NotNull LockstepGameScenario scenario, @NotNull Path folder,
                                                             @NotNull NetworkGameSettings settings) {
        return new RoomSessionFactory(new DirectWorkService().getRoot(), NetworkClock.SYSTEM, createIdentity(), new ScenarioGames(scenario, folder),
                                      settings, null);
    }

    private static void runStarted(@NotNull Path folder, @NotNull StartedTest test) throws IOException {
        runStarted(folder, null, test);
    }

    private static void runStarted(@NotNull Path folder, @Nullable TransportTimeouts timeouts, @NotNull StartedTest test) throws IOException {
        LockstepGameScenario scenario = new LockstepGameScenario();
        MapReference map = scenario.createSetup(SEED).getMap();
        Path hostFolder = Files.createDirectories(folder.resolve("host"));
        Path joinerFolder = Files.createDirectories(folder.resolve("joiner"));
        NetworkGameSettings defaults = createSettings(scenario);
        NetworkGameSettings settings = timeouts == null ? defaults : defaults.withTimeouts(timeouts);
        RoomSessionFactory hostFactory = createFactory(scenario, hostFolder, settings);
        RoomSessionFactory joinerFactory = createFactory(scenario, joinerFolder, settings);
        RoomState room = createRoom(map, settings);
        LanNetwork hostNetwork = openNetwork();
        LanRoomDirectory directory = new LanRoomDirectory(hostNetwork, NetworkClock.SYSTEM, createIdentity(), List.of());
        RoomJoin<NetworkAddress> join = RoomJoin.direct(hostNetwork.getLocalAddress(), NO_PASSWORD);

        Files.write(hostFolder.resolve("twin-rocks" + EXTENSION), MapTestResources.read(MapTestResources.TWIN_ROCKS));

        try (RoomSession<NetworkAddress> host = hostFactory.host(hostNetwork, new ScenarioRules(scenario), room, "host", NO_PASSWORD, directory,
                                                                 ROOM_NAME);
             RoomSession<NetworkAddress> joiner = joinerFactory.join(openNetwork(), join, "joiner")) {
            Machines machines = new Machines(host, joiner);
            LobbyHost<?> hostLobby = Assertions.assertInstanceOf(LobbyHost.class, host.getLobby());

            Assertions.assertNotNull(hostLobby.findPublishedRoom(), "the host publishes the room in the directory");

            waitUntil(() -> {
                RoomMember local = joiner.getLobby().findLocalMember();

                return local != null && local.getMapState() == LobbyMapState.PRESENT;
            }, machines::poll);

            joiner.getLobby().request(RoomChange.ready(true));
            host.getLobby().request(RoomChange.ready(true));
            waitUntil(host::isReadyToStart, machines::poll);
            host.start(SEED);
            waitUntil(() -> joiner.getNetworkGame().isStarted(), machines::poll);
            test.run(machines);
        }
    }

    private static void runTick(@NotNull RoomSession<?> room, int @NotNull [] ticks, int index) {
        if (room.runTick()) {
            ticks[index]++;
        }
    }

    private static @NotNull LockstepPeer findOtherPeer(@NotNull PeerMessages<?> messages) {
        for (LockstepPeer peer : messages.getPeers()) {
            if (peer != messages.getLocalPeer()) {
                return peer;
            }
        }

        return Assertions.fail("the game has no other participant");
    }

    private static void assertLine(@NotNull LockstepPeer peer, @NotNull String name, @NotNull String text, @NotNull RoomChatLine line) {
        Assertions.assertSame(peer, line.getPeer());
        Assertions.assertEquals(name, line.getName());
        Assertions.assertEquals(text, line.getText());
    }

    private static void waitUntil(@NotNull BooleanSupplier condition, @NotNull Runnable round) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);

        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            round.run();
        }

        Assertions.assertTrue(condition.getAsBoolean(), "the machines did not get there in time");
    }

    private static void pollRoom(@NotNull RoomSession<?> room) {
        try {
            room.poll();
        } catch (IOException exception) {
            Assertions.fail(exception);
        }
    }


    @Test
    void a_room_that_cannot_be_hosted_or_joined_closes_its_network(@TempDir @NotNull Path folder) throws IOException {
        LockstepGameScenario scenario = new LockstepGameScenario();
        NetworkGameSettings settings = createSettings(scenario);
        RoomSessionFactory factory = createFactory(scenario, folder, settings);
        RoomState room = createRoom(scenario.createSetup(SEED).getMap(), settings);

        try (LanNetwork hostNetwork = openNetwork();
             LanNetwork joinerNetwork = openNetwork()) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> factory.host(hostNetwork, new ScenarioRules(scenario), room, "host",
                                                                                       NO_PASSWORD, null, ROOM_NAME), "the folder has no map");
            Assertions.assertThrows(IllegalStateException.class, () -> hostNetwork.openPort(GameNetwork.LOBBY_PORT), "the network is closed");

            joinerNetwork.openPort(GameNetwork.LOBBY_PORT);

            Assertions.assertThrows(IllegalStateException.class,
                                    () -> factory.join(joinerNetwork, RoomJoin.direct(hostNetwork.getLocalAddress(), NO_PASSWORD), "joiner"),
                                    "the lobby port is open");
            Assertions.assertThrows(IllegalStateException.class, () -> joinerNetwork.openPort(GameNetwork.MESSAGE_PORT), "the network is closed");
        }
    }

    @Test
    void a_room_is_hosted_and_joined_on_connections_of_a_room_network(@TempDir @NotNull Path folder) throws IOException {
        LockstepGameScenario scenario = new LockstepGameScenario();
        NetworkGameSettings settings = createSettings(scenario);
        RoomSessionFactory factory = createFactory(scenario, folder, settings);
        ScenarioRules rules = new ScenarioRules(scenario);
        RoomState room = createRoom(scenario.createSetup(SEED).getMap(), settings);
        NetworkAddress hostAddress = findFreeAddress();

        try (LanRoomNetwork hostRooms = new LanRoomNetwork(createIdentity(), hostAddress);
             LanRoomNetwork guestRooms = new LanRoomNetwork(createIdentity(), hostAddress)) {
            Assertions.assertThrows(IllegalArgumentException.class, () -> factory.host(hostRooms, rules, room, "host", NO_PASSWORD, ROOM_NAME),
                                    "the folder has no map");

            Files.write(folder.resolve("twin-rocks" + EXTENSION), MapTestResources.read(MapTestResources.TWIN_ROCKS));

            // The port is free again only if the refused room closed its connection.
            try (RoomSession<NetworkAddress> host = factory.host(hostRooms, rules, room, "host", NO_PASSWORD, ROOM_NAME)) {
                waitUntil(() -> !guestRooms.getRooms().isEmpty(), () -> {
                    pollRoom(host);
                    guestRooms.update();
                });

                FoundRoom<NetworkAddress> found = guestRooms.getRooms().getFirst();

                Assertions.assertEquals(ROOM_NAME, found.getDescription().getRoomName());

                try (RoomSession<NetworkAddress> joiner = factory.join(guestRooms, found, NO_PASSWORD, "joiner")) {
                    waitUntil(() -> joiner.getLobby().findLocalMember() != null, () -> {
                        pollRoom(host);
                        pollRoom(joiner);
                    });
                }

                RoomJoin<NetworkAddress> direct = RoomJoin.direct(hostAddress, NO_PASSWORD);

                try (RoomSession<NetworkAddress> joiner = factory.join(guestRooms, direct, "typing joiner")) {
                    waitUntil(() -> joiner.getLobby().findLocalMember() != null, () -> {
                        pollRoom(host);
                        pollRoom(joiner);
                    });
                }
            }
        }
    }

    @Test
    void the_first_tick_waits_until_every_machine_is_ready_and_chat_reaches_the_other_machine_during_play(@TempDir @NotNull Path folder) throws IOException {
        runStarted(folder, machines -> {
            RoomSession<NetworkAddress> host = machines.host;
            RoomSession<NetworkAddress> joiner = machines.joiner;
            long holdEnd = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(HOLD_MILLIS);

            host.reportReady();

            while (System.nanoTime() < holdEnd) {
                Assertions.assertFalse(host.runTick(), "the host's first tick waits for the joiner");
                Assertions.assertFalse(joiner.runTick(), "the joiner's first tick waits for its own report");
            }

            Assertions.assertFalse(host.isEveryoneReady());

            joiner.reportReady();

            int[] ticks = new int[2];

            waitUntil(() -> ticks[0] >= TICK_COUNT && ticks[1] >= TICK_COUNT, () -> {
                runTick(host, ticks, 0);
                runTick(joiner, ticks, 1);
            });

            PeerMessages<NetworkAddress> hostMessages = Objects.requireNonNull(host.getNetworkGame().findMessages());
            PeerMessages<NetworkAddress> joinerMessages = Objects.requireNonNull(joiner.getNetworkGame().findMessages());
            GameChat hostChat = host.createChat();
            GameChat joinerChat = joiner.createChat();
            List<RoomChatLine> hostLines = new ArrayList<>();
            List<RoomChatLine> joinerLines = new ArrayList<>();
            String longest = "x".repeat(GameChat.MAXIMUM_TEXT_LENGTH);
            RoomChatLine whisper = Objects.requireNonNull(joinerChat.sendTo("HOST", "you too"), "a name matches in any case");

            assertLine(joinerMessages.getLocalPeer(), "joiner", "you too", whisper);
            Assertions.assertNull(joinerChat.sendTo("joiner", "me"), "a member does not whisper to itself");
            assertLine(hostMessages.getLocalPeer(), "host", "gl hf", hostChat.send("gl hf"));
            assertLine(hostMessages.getLocalPeer(), "host", longest, hostChat.send(longest + "x"));

            waitUntil(() -> hostLines.size() == 1 && joinerLines.size() == 2, () -> {
                host.runTick();
                joiner.runTick();

                RoomChatLine hostLine = hostChat.receive();
                RoomChatLine joinerLine = joinerChat.receive();

                if (hostLine != null) {
                    hostLines.add(hostLine);
                }

                if (joinerLine != null) {
                    joinerLines.add(joinerLine);
                }
            });

            assertLine(findOtherPeer(hostMessages), "joiner", "you too", hostLines.getFirst());
            assertLine(findOtherPeer(joinerMessages), "host", "gl hf", joinerLines.getFirst());
            assertLine(findOtherPeer(joinerMessages), "host", longest, joinerLines.getLast());
        });
    }

    @Test
    void run_due_ticks_should_run_no_tick_until_every_machine_is_ready_and_then_only_the_elapsed_ticks(@TempDir @NotNull Path folder) throws IOException {
        runStarted(folder, machines -> {
            RoomSession<NetworkAddress> host = machines.host;
            RoomSession<NetworkAddress> joiner = machines.joiner;
            long holdEnd = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(HOLD_MILLIS);

            host.reportReady();

            while (System.nanoTime() < holdEnd) {
                Assertions.assertEquals(0, host.runDueTicks(STEP_MILLIS), "the host's ticks wait for the joiner");
                Assertions.assertEquals(0, joiner.runDueTicks(STEP_MILLIS), "the joiner's ticks wait for its own report");
            }

            joiner.reportReady();
            waitUntil(() -> host.isEveryoneReady() && joiner.isEveryoneReady(), machines::poll);

            int[] ticks = new int[2];
            long[] elapsedMillis = new long[1];

            waitUntil(() -> ticks[0] >= TICK_COUNT && ticks[1] >= TICK_COUNT, () -> {
                ticks[0] += host.runDueTicks(STEP_MILLIS);
                ticks[1] += joiner.runDueTicks(STEP_MILLIS);
                elapsedMillis[0] += STEP_MILLIS;
            });

            TickRate tickRate = host.getSettings().getTickRate();
            long elapsedMicroseconds = TimeUnit.MILLISECONDS.toMicros(elapsedMillis[0]);

            Assertions.assertTrue(tickRate.toMicroseconds(ticks[0]) <= elapsedMicroseconds, "the host runs no more ticks than the time allows");
            Assertions.assertTrue(tickRate.toMicroseconds(ticks[1]) <= elapsedMicroseconds, "the joiner runs no more ticks than the time allows");
        });
    }

    @Test
    void a_machine_that_leaves_before_it_is_ready_no_longer_holds_the_first_tick(@TempDir @NotNull Path folder) throws IOException {
        runStarted(folder, machines -> {
            RoomSession<NetworkAddress> host = machines.host;
            RoomSession<NetworkAddress> joiner = machines.joiner;
            int[] ticks = new int[1];

            host.reportReady();
            joiner.getNetworkGame().leave();

            Assertions.assertThrows(IllegalStateException.class, joiner::reportReady, "a machine that left reports nothing");

            waitUntil(host::isEveryoneReady, () -> {
                host.runTick();
                joiner.runTick();
            });
            waitUntil(() -> ticks[0] >= TICK_COUNT, () -> {
                runTick(host, ticks, 0);
                joiner.runTick();
            });
        });
    }

    @Test
    void a_machine_that_never_reports_it_is_ready_no_longer_holds_the_first_tick_after_the_drop_time(@TempDir @NotNull Path folder) throws IOException {
        runStarted(folder, SHORT_TIMEOUTS, machines -> {
            RoomSession<NetworkAddress> host = machines.host;
            RoomSession<NetworkAddress> joiner = machines.joiner;
            PeerMessages<NetworkAddress> hostMessages = host.getNetworkGame().findMessages();
            PeerMessages<NetworkAddress> joinerMessages = joiner.getNetworkGame().findMessages();
            NetworkSession hostSession = host.getNetworkGame().findNetworkSession();
            long reportedMillis = NetworkClock.SYSTEM.getMillis();
            int[] ticks = new int[1];

            Assertions.assertNotNull(hostMessages);
            Assertions.assertNotNull(joinerMessages);
            Assertions.assertNotNull(hostSession);

            host.reportReady();
            waitUntil(host::isEveryoneReady, () -> {
                host.runTick();
                joiner.runTick();
            });

            Assertions.assertTrue(NetworkClock.SYSTEM.getMillis() - reportedMillis >= SHORT_DROP_MILLIS, "the host waits the drop time");
            Assertions.assertTrue(hostMessages.isDeparted(findOtherPeer(hostMessages)), "the host removed the joiner from the messages");

            waitUntil(() -> ticks[0] >= TICK_COUNT, () -> {
                runTick(host, ticks, 0);
                joiner.runTick();
            });
            waitUntil(() -> joinerMessages.isDeparted(findOtherPeer(joinerMessages)), () -> {
                host.runTick();
                joiner.runTick();
            });

            Assertions.assertEquals(DepartureKind.DROPPED, hostSession.getDepartures().getFirst().getKind(), "the transport dropped the joiner");
            Assertions.assertFalse(joiner.isEveryoneReady(), "the joiner never reported it is ready");
        });
    }
}
