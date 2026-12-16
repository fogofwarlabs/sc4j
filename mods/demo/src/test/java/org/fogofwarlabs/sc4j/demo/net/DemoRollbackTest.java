package org.fogofwarlabs.sc4j.demo.net;

import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomSearch;
import org.fogofwarlabs.sc4j.beaconlink.api.ParticipantIdentity;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.beaconlink.test.nat.NatType;
import org.fogofwarlabs.sc4j.demo.game.DemoGameScenario;
import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.demo.map.DemoMaps;
import org.fogofwarlabs.sc4j.demo.order.DemoOrders;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommand;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplay;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.rollback.RollbackSession;
import org.fogofwarlabs.sc4j.engine.rollback.SnapshotIntervalSetting;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.NetworkSession;
import org.fogofwarlabs.sc4j.engine.session.SessionKind;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Tests the demo's tick-stamped network games: two machines that start a game allowing rollback from the demo's lobby, over UDP on 127.0.0.1
 * through a link with latency, jitter and loss with the joiner capturing a snapshot only every few ticks, and over Beacon.Link on 127.0.0.1
 * behind emulated NATs, play the same confirmed ticks (the same state hash after every tick), record the same replay, which plays back to the
 * same state hashes, and detect no desync.
 */
final class DemoRollbackTest {
    private static final long SEED = 20261201L;
    private static final int ORDER_TICK = 120;
    private static final int TICK_COUNT = 600;
    private static final int COMMAND_COUNT = 2;

    private static final long WAIT_SECONDS = 120L;
    private static final long LINK_MILLIS = 60_000L;
    private static final long LINK_STEP_MILLIS = 100L;

    private static final long LATENCY_MILLIS = 15L;
    private static final long JITTER_MILLIS = 30L;
    private static final int LOSS_PERCENT = 5;
    private static final int SNAPSHOT_INTERVAL = 4;

    /**
     * Holds one machine of a game in this JVM: its room's started network game, its recording and the state hash after the latest run of
     * every tick.
     */
    private static final class Machine {
        private final @NotNull NetworkGame<?> network;
        private final @NotNull Game game;
        private final @NotNull GameSession gameSession;
        private final @NotNull NetworkSession session;
        private final @NotNull GameRecording recording;

        private final @NotNull List<@NotNull Long> tickHashes;

        private boolean ordered;

        private Machine(@NotNull DemoLobby<?> room) {
            NetworkGame<?> started = room.getNetworkGame();
            Game startedGame = started.getGame();
            GameSession startedSession = started.getSession();
            NetworkSession startedNetwork = started.getNetworkSession();
            GameRecording startedRecording = room.getRecording();

            Assertions.assertNotNull(startedGame, "the room's game started");
            Assertions.assertNotNull(startedSession, "the room's game started");
            Assertions.assertNotNull(startedNetwork, "the room's game started");
            Assertions.assertNotNull(startedRecording, "the room's game started");

            this.network     = started;
            this.game        = startedGame;
            this.gameSession = startedSession;
            this.session     = startedNetwork;
            this.recording   = startedRecording;

            this.tickHashes = new ArrayList<>();

            this.ordered = false;

            this.session.getSimulation().addTickListener((game, tick) -> {
                long hash = game.computeStateHash();

                if (tick < this.tickHashes.size()) {
                    this.tickHashes.set(tick, hash);
                } else {
                    this.tickHashes.add(hash);
                }
            });
        }

        /**
         * Runs the next tick up to the game's last tick; the person sends a worker to scout once the game reached the order tick. Past the last
         * tick the machine only brings its game up to date.
         */
        private void step(@NotNull DemoGames games, @NotNull DemoOrders orders) {
            if (this.session.getSimulation().getTick() >= TICK_COUNT) {
                this.network.update();

                return;
            }

            Player person = this.gameSession.getLocalPlayer();
            CommandSink sink = this.gameSession.getCommandSink();

            if (!this.ordered && this.session.getSimulation().getTick() >= ORDER_TICK && person != null && sink != null) {
                IssueOrderCommand command = games.createScoutOrder(this.game, person);

                Assertions.assertNotNull(command, "the person has a worker and the map another start location");

                sink.submit(person, orders.getOrderCommand(), command);
                this.ordered = true;
            }

            this.network.runTick();
        }

        private boolean isDone() {
            return this.session.getSimulation().getTick() >= TICK_COUNT && this.session.isSettled();
        }

        /**
         * Answers the other machine between ticks, for example after leaving.
         */
        private void poll() {
            try {
                this.network.poll();
            } catch (IOException exception) {
                Assertions.fail(exception);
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

    private static void assertSameGame(@NotNull DemoGameScenario scenario, @NotNull EngineReplayFormat format,
                                       @NotNull Machine first, @NotNull Machine second) throws IOException {
        byte[] firstReplay = first.recording.write();
        EngineReplay replay = format.read(firstReplay);
        List<Long> playedBack = scenario.playBack(format.readPlayback(firstReplay)).getTickHashes();

        Assertions.assertEquals(TICK_COUNT, first.tickHashes.size(), "a state hash after every tick");
        Assertions.assertEquals(first.tickHashes, second.tickHashes, "the same state hash after every tick");
        Assertions.assertArrayEquals(firstReplay, second.recording.write(), "both machines record the same replay");
        Assertions.assertEquals(COMMAND_COUNT, replay.getCommandCount(), "the scout orders of both people");
        Assertions.assertEquals(first.tickHashes, playedBack.subList(0, TICK_COUNT), "the replay plays the game back");
        Assertions.assertEquals(0, first.session.getHashExchange().getDesyncMonitor().getMismatchCount());
        Assertions.assertEquals(0, second.session.getHashExchange().getDesyncMonitor().getMismatchCount());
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

    private static void pollLink(@NotNull ClientScenario link) {
        try {
            link.pollAll();
        } catch (IOException exception) {
            Assertions.fail(exception);
        }
    }


    @Test
    void two_machines_with_sparse_snapshots_start_from_the_lobby_and_play_the_same_ticks_over_jittery_udp() throws IOException, ManifestException {
        try (DemoGameScenario scenario = new DemoGameScenario()) {
            DemoGames games = scenario.getGames();
            DemoNetworkSettings settings = DemoNetworkSettings.ANY_PORTS.withLink(new LinkConditions(LATENCY_MILLIS, JITTER_MILLIS, LOSS_PERCENT));
            DemoNetworkSettings joinerSettings = settings.withSnapshotIntervalSetting(SnapshotIntervalSetting.fixed(SNAPSHOT_INTERVAL));
            DemoOrders orders = scenario.getContent().getOrders();
            ModIdentity identity = DemoGameScenario.createIdentity();
            MapReference map = scenario.getMaps().requireReference(DemoMaps.ASHEN_FORD);
            EngineReplayFormat format = new EngineReplayFormat(identity, orders.getCommands(), scenario.getContent().createSetupCodec());

            try (DemoLobby<InetSocketAddress> host = DemoLobby.host(settings, identity, games, "host", DemoLobby.createRoomName("host"), map,
                                                                    format, NetworkClock.SYSTEM, new DirectWorkService().getRoot());
                 DemoLobby<InetSocketAddress> joiner = DemoLobby.join(joinerSettings, identity, games, "joiner",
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

                host.setSessionRules(SessionRules.TICK_STAMPED_DEFAULTS);
                waitUntil(() -> {
                    RoomMember local = joiner.getLobby().getLocalMember();

                    return local != null && local.getMapState() == LobbyMapState.PRESENT;
                }, poll);

                joiner.getLobby().request(RoomChange.ready(true));
                host.getLobby().request(RoomChange.ready(true));
                waitUntil(host::isReadyToStart, poll);

                host.start(ControllerKind.COMPUTER, SEED);
                waitUntil(() -> joiner.getLobby().getLobbyState() == LobbyState.STARTED, poll);

                NetworkGameStart<InetSocketAddress> joinerStart = joiner.getLobby().getStart();

                Assertions.assertNotNull(joinerStart);
                Assertions.assertEquals(SessionKind.TICK_STAMPED, joinerStart.getRules().getKind(), "the joiner takes the host's tick-stamped game");

                Machine first = new Machine(host);
                Machine second = new Machine(joiner);

                Assertions.assertEquals(Timeline.DEFAULT_SNAPSHOT_INTERVAL,
                                        Assertions.assertInstanceOf(RollbackSession.class, first.session).getSnapshotInterval());
                Assertions.assertEquals(SNAPSHOT_INTERVAL, Assertions.assertInstanceOf(RollbackSession.class, second.session).getSnapshotInterval(),
                                        "each machine chooses its own");

                waitUntil(() -> first.isDone() && second.isDone(), () -> {
                    first.step(games, orders);
                    second.step(games, orders);
                });

                first.network.leave();
                second.network.leave();
                waitUntil(() -> first.network.isDepartureComplete() && second.network.isDepartureComplete(), () -> {
                    first.poll();
                    second.poll();
                });

                assertSameGame(scenario, format, first, second);
            }
        }
    }

    @Test
    void two_machines_over_beacon_link_start_a_rollback_game_from_the_room_and_play_the_same_ticks() throws IOException, ManifestException {
        try (DemoGameScenario scenario = new DemoGameScenario();
             ClientScenario link = new ClientScenario()) {
            DemoGames games = scenario.getGames();
            DemoOrders orders = scenario.getContent().getOrders();
            ModIdentity identity = DemoGameScenario.createIdentity();
            MapReference map = scenario.getMaps().requireReference(DemoMaps.ASHEN_FORD);
            EngineReplayFormat format = new EngineReplayFormat(identity, orders.getCommands(), scenario.getContent().createSetupCodec());
            NetworkClock lobbyClock = link.getClock()::getEpochMillis;
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            BeaconLinkClient hostClient = openLinkClient(link, node, NatType.PORT_RESTRICTED, identity);
            BeaconLinkClient joinerClient = openLinkClient(link, node, NatType.ADDRESS_RESTRICTED, identity);

            try (DemoLobby<LinkParticipant> host = DemoLobby.host(hostClient, identity, games, "host", DemoLobby.createRoomName("host"), map,
                                                                  DemoNetworkSettings.ROOM_CAPACITY, DemoNetworkSettings.DEFAULT_TURN_RATE, "",
                                                                  format, lobbyClock, new DirectWorkService().getRoot());
                 DemoLobby<LinkParticipant> joiner = DemoLobby.join(joinerClient, findLinkRoom(link, joinerClient), identity, games, "joiner", "",
                                                                    format, lobbyClock, new DirectWorkService().getRoot())) {
                ClientScenario.PollAction pollRooms = () -> {
                    host.poll();
                    joiner.poll();
                };

                host.setSessionRules(SessionRules.TICK_STAMPED_DEFAULTS);
                link.addPollAction(pollRooms);
                link.advanceUntil(() -> {
                    RoomMember local = joiner.getLobby().getLocalMember();

                    return local != null && local.getMapState() == LobbyMapState.PRESENT;
                }, LINK_MILLIS, LINK_STEP_MILLIS, "the joiner has the map");

                host.getLobby().request(RoomChange.ready(true));
                joiner.getLobby().request(RoomChange.ready(true));
                link.advanceUntil(host::isReadyToStart, LINK_MILLIS, LINK_STEP_MILLIS, "every member is ready and connected");

                host.start(ControllerKind.COMPUTER, SEED);
                link.advanceUntil(() -> joiner.getLobby().getLobbyState() == LobbyState.STARTED,
                                  LINK_MILLIS, LINK_STEP_MILLIS, "the start reaches the joiner");

                link.removePollAction(pollRooms);

                NetworkGameStart<LinkParticipant> joinerStart = joiner.getLobby().getStart();

                Assertions.assertNotNull(joinerStart);
                Assertions.assertEquals(SessionKind.TICK_STAMPED, joinerStart.getRules().getKind(), "the joiner takes the host's tick-stamped game");

                Machine first = new Machine(host);
                Machine second = new Machine(joiner);
                long gameStart = System.nanoTime();
                long protocolStart = link.getClock().getEpochMillis();

                waitUntil(() -> first.isDone() && second.isDone(), () -> {
                    first.step(games, orders);
                    second.step(games, orders);

                    // Advances the protocol clock with real time while the game runs.
                    long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - gameStart);

                    link.getClock().advance(protocolStart + elapsed - link.getClock().getEpochMillis());
                    pollLink(link);
                });

                first.network.leave();
                second.network.leave();
                waitUntil(() -> first.network.isDepartureComplete() && second.network.isDepartureComplete(), () -> {
                    long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - gameStart);

                    link.getClock().advance(Math.max(0L, protocolStart + elapsed - link.getClock().getEpochMillis()));
                    first.poll();
                    second.poll();
                    pollLink(link);
                });

                assertSameGame(scenario, format, first, second);
            }
        }
    }
}
