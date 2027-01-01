package org.fogofwarlabs.sc4j.engine.mod.room;

import org.fogofwarlabs.sc4j.beaconlink.api.LinkNetwork;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomDirectory;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.beaconlink.test.nat.NatType;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.net.room.NetworkGameSettings;
import org.fogofwarlabs.sc4j.engine.net.room.RoomSession;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommand;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplay;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.rollback.RollbackSession;
import org.fogofwarlabs.sc4j.engine.rollback.SnapshotIntervalSetting;
import org.fogofwarlabs.sc4j.engine.session.GameSession;
import org.fogofwarlabs.sc4j.engine.session.InputExchange;
import org.fogofwarlabs.sc4j.engine.session.NetworkSession;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.NetworkClock;
import org.fogofwarlabs.sc4j.net.discovery.RoomJoin;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Tests tick-stamped network games of a mod's games: two machines that start a game allowing rollback from a room, over UDP on 127.0.0.1
 * through a link with latency, jitter and loss with the guest capturing a snapshot only every few ticks, and over Beacon.Link on 127.0.0.1
 * behind emulated NATs, play the same confirmed ticks (the same state hash after every tick), record the same replay, which plays back to the
 * same state hashes, and detect no desync.
 */
final class ModRoomRollbackTest {
    private static final long SEED = 20261201L;
    private static final int ORDER_TICK = 120;
    private static final int TICK_COUNT = 600;
    private static final int COMMAND_COUNT = 2;

    private static final long LATENCY_MILLIS = 15L;
    private static final long JITTER_MILLIS = 30L;
    private static final int LOSS_PERCENT = 5;
    private static final int SNAPSHOT_INTERVAL = 4;

    private static final @NotNull String LOOPBACK = "127.0.0.1";
    private static final int ANY_PORT = 0;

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

        private Machine(@NotNull RoomSession<?> room) {
            NetworkGame<?> started = room.getNetworkGame();
            Game startedGame = started.findGame();
            GameSession startedSession = started.findSession();
            NetworkSession startedNetwork = started.findNetworkSession();
            GameRecording startedRecording = room.findRecording();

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
        private void step(@NotNull RoomGameScenario scenario) {
            if (this.session.getSimulation().getTick() >= TICK_COUNT) {
                this.network.update();

                return;
            }

            Player person = this.gameSession.findLocalPlayer();
            CommandSink sink = this.gameSession.findCommandSink();

            if (!this.ordered && this.session.getSimulation().getTick() >= ORDER_TICK && person != null && sink != null) {
                IssueOrderCommand command = scenario.createScoutOrder(this.game, person);

                Assertions.assertNotNull(command, "the person has a worker and the map another start location");

                sink.submit(person, scenario.getStandardCommands().getOrderCommand(), command);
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

    private static void assertSameGame(@NotNull RoomGameScenario scenario, @NotNull Machine first, @NotNull Machine second) throws IOException {
        EngineReplayFormat format = scenario.getReplayFormat();
        byte[] firstReplay = first.recording.write();
        EngineReplay replay = format.read(firstReplay);
        List<Long> playedBack = scenario.playBack(format.readPlayback(firstReplay));

        Assertions.assertEquals(TICK_COUNT, first.tickHashes.size(), "a state hash after every tick");
        Assertions.assertEquals(first.tickHashes, second.tickHashes, "the same state hash after every tick");
        Assertions.assertArrayEquals(firstReplay, second.recording.write(), "both machines record the same replay");
        Assertions.assertEquals(COMMAND_COUNT, replay.getCommandCount(), "the scout orders of both people");
        Assertions.assertEquals(first.tickHashes, playedBack.subList(0, TICK_COUNT), "the replay plays the game back");
        Assertions.assertEquals(0, first.session.getHashExchange().getDesyncMonitor().getDesyncCount());
        Assertions.assertEquals(0, second.session.getHashExchange().getDesyncMonitor().getDesyncCount());
    }

    /**
     * Plays the started tick-stamped game of two rooms over Beacon.Link to the last tick with the protocol clock in real time, leaves it and
     * asserts that both machines played the same game.
     */
    private static void playStarted(@NotNull RoomGameScenario scenario, @NotNull ClientScenario link, @NotNull RoomSession<LinkParticipant> host,
                                    @NotNull RoomSession<LinkParticipant> joiner) throws IOException {
        NetworkGameStart<LinkParticipant> joinerStart = joiner.getLobby().findStart();

        Assertions.assertNotNull(joinerStart);
        Assertions.assertEquals(InputExchange.TICK_STAMPED, joinerStart.getRules().getInputExchange(),
                                "the joiner takes the host's tick-stamped game");

        Machine first = new Machine(host);
        Machine second = new Machine(joiner);
        long gameStart = System.nanoTime();
        long protocolStart = link.getClock().getEpochMillis();

        RoomGameScenario.waitUntil(() -> first.isDone() && second.isDone(), () -> {
            first.step(scenario);
            second.step(scenario);

            // Advances the protocol clock with real time while the game runs.
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - gameStart);

            link.getClock().advance(protocolStart + elapsed - link.getClock().getEpochMillis());
            RoomGameScenario.pollLink(link);
        });

        first.network.leave();
        second.network.leave();
        RoomGameScenario.waitUntil(() -> first.network.isDepartureComplete() && second.network.isDepartureComplete(), () -> {
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - gameStart);

            link.getClock().advance(Math.max(0L, protocolStart + elapsed - link.getClock().getEpochMillis()));
            first.poll();
            second.poll();
            RoomGameScenario.pollLink(link);
        });

        assertSameGame(scenario, first, second);
    }


    @Test
    void two_machines_with_sparse_snapshots_start_from_the_room_and_play_the_same_ticks_over_jittery_udp() throws IOException {
        RoomGameScenario scenario = new RoomGameScenario();
        NetworkGameSettings settings = scenario.getSettings().withLinkConditions(new LinkConditions(LATENCY_MILLIS, JITTER_MILLIS, LOSS_PERCENT));
        NetworkGameSettings joinerSettings = settings.withSnapshotIntervalSetting(SnapshotIntervalSetting.fixed(SNAPSHOT_INTERVAL));

        scenario.getRoomRules().setMemberKind(ControllerKind.COMPUTER);

        try (RoomSession<NetworkAddress> host = scenario.host(LanNetwork.open(NetworkAddress.parse(LOOPBACK, ANY_PORT)), null,
                                                              RoomGameScenario.PLAYER_COUNT, "host", settings, NetworkClock.SYSTEM);
             RoomSession<NetworkAddress> joiner = scenario.join(LanNetwork.open(NetworkAddress.parse(LOOPBACK, ANY_PORT)),
                                                                RoomJoin.direct(host.getNetwork().getLocalAddress(), RoomGameScenario.NO_PASSWORD),
                                                                "joiner", joinerSettings, NetworkClock.SYSTEM)) {
            Runnable poll = () -> {
                RoomGameScenario.pollRoom(host);
                RoomGameScenario.pollRoom(joiner);
            };

            host.getLobby().request(RoomChange.rules(SessionRules.TICK_STAMPED_DEFAULTS));
            RoomGameScenario.waitUntil(() -> {
                RoomMember local = joiner.getLobby().findLocalMember();

                return local != null && local.getMapState() == LobbyMapState.PRESENT;
            }, poll);

            joiner.getLobby().request(RoomChange.ready(true));
            host.getLobby().request(RoomChange.ready(true));
            RoomGameScenario.waitUntil(host::isReadyToStart, poll);

            host.start(SEED);
            RoomGameScenario.waitUntil(() -> joiner.getLobby().getLobbyState() == LobbyState.STARTED, poll);

            NetworkGameStart<NetworkAddress> joinerStart = joiner.getLobby().findStart();

            Assertions.assertNotNull(joinerStart);
            Assertions.assertEquals(InputExchange.TICK_STAMPED, joinerStart.getRules().getInputExchange(),
                                    "the joiner takes the host's tick-stamped game");

            Machine first = new Machine(host);
            Machine second = new Machine(joiner);

            Assertions.assertEquals(Timeline.DEFAULT_SNAPSHOT_INTERVAL,
                                    Assertions.assertInstanceOf(RollbackSession.class, first.session).getSnapshotInterval());
            Assertions.assertEquals(SNAPSHOT_INTERVAL, Assertions.assertInstanceOf(RollbackSession.class, second.session).getSnapshotInterval(),
                                    "each machine chooses its own");

            RoomGameScenario.waitUntil(() -> first.isDone() && second.isDone(), () -> {
                first.step(scenario);
                second.step(scenario);
            });

            first.network.leave();
            second.network.leave();
            RoomGameScenario.waitUntil(() -> first.network.isDepartureComplete() && second.network.isDepartureComplete(), () -> {
                first.poll();
                second.poll();
            });

            assertSameGame(scenario, first, second);
        }
    }

    @Test
    void two_machines_over_beacon_link_start_a_rollback_game_from_the_room_and_play_the_same_ticks() throws IOException {
        RoomGameScenario scenario = new RoomGameScenario();

        scenario.getRoomRules().setMemberKind(ControllerKind.COMPUTER);

        try (ClientScenario link = new ClientScenario()) {
            NetworkClock lobbyClock = link.getClock()::getEpochMillis;
            PeerSocket node = link.openNode(ClientScenario.createNodeConfiguration());
            LinkNetwork hostNetwork = new LinkNetwork(RoomGameScenario.openLinkClient(link, node, NatType.PORT_RESTRICTED, scenario.getIdentity()));
            BeaconLinkClient joinerClient = RoomGameScenario.openLinkClient(link, node, NatType.ADDRESS_RESTRICTED, scenario.getIdentity());
            LinkNetwork joinerNetwork = new LinkNetwork(joinerClient);

            try (RoomSession<LinkParticipant> host = scenario.host(hostNetwork, new LinkRoomDirectory(hostNetwork), RoomGameScenario.PLAYER_COUNT,
                                                                   "host", scenario.getSettings(), lobbyClock)) {
                RoomJoin<LinkParticipant> join = new LinkRoomDirectory(joinerNetwork).join(RoomGameScenario.findLinkRoom(link, joinerClient),
                                                                                           RoomGameScenario.NO_PASSWORD);

                try (RoomSession<LinkParticipant> joiner = scenario.join(joinerNetwork, join, "joiner", scenario.getSettings(), lobbyClock)) {
                    ClientScenario.PollAction pollRooms = () -> {
                        host.poll();
                        joiner.poll();
                    };

                    host.getLobby().request(RoomChange.rules(SessionRules.TICK_STAMPED_DEFAULTS));
                    link.addPollAction(pollRooms);
                    link.advanceUntil(() -> {
                        RoomMember local = joiner.getLobby().findLocalMember();

                        return local != null && local.getMapState() == LobbyMapState.PRESENT;
                    }, RoomGameScenario.LINK_MILLIS, RoomGameScenario.LINK_STEP_MILLIS, "the joiner has the map");

                    host.getLobby().request(RoomChange.ready(true));
                    joiner.getLobby().request(RoomChange.ready(true));
                    link.advanceUntil(host::isReadyToStart, RoomGameScenario.LINK_MILLIS, RoomGameScenario.LINK_STEP_MILLIS,
                                      "every member is ready and connected");

                    host.start(SEED);
                    link.advanceUntil(() -> joiner.getLobby().getLobbyState() == LobbyState.STARTED, RoomGameScenario.LINK_MILLIS,
                                      RoomGameScenario.LINK_STEP_MILLIS, "the start reaches the joiner");

                    link.removePollAction(pollRooms);
                    playStarted(scenario, link, host, joiner);
                }
            }
        }
    }
}
