package org.fogofwarlabs.sc4j.demo.net;

import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.demo.game.DemoGameScenario;
import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.demo.map.DemoMaps;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.lockstep.DepartureKind;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.mod.identity.ModIdentity;
import org.fogofwarlabs.sc4j.engine.net.game.PeerMessages;
import org.fogofwarlabs.sc4j.engine.net.lobby.LobbyMapState;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomChange;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomMember;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.session.NetworkSession;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.net.NetworkClock;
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
 * Tests the demo network game's ready step and chat with two machines over the UDP transport on 127.0.0.1, started from the demo's lobby: the
 * first tick waits on both machines until each reported it is ready, a machine that leaves before it is ready or does not report within the
 * drop time stops holding the others, and during play a chat line reaches every other machine and a whispered line the member of its name.
 */
final class DemoGameMessagesTest {
    private static final long SEED = 20261206L;
    private static final long WAIT_SECONDS = 120L;
    private static final long HOLD_MILLIS = 500L;
    private static final int TICK_COUNT = 30;

    private static final long SHORT_OVERDUE_MILLIS = 250L;
    private static final long SHORT_DROP_MILLIS = 500L;
    private static final @NotNull TransportTimeouts SHORT_TIMEOUTS = new TransportTimeouts(
            TransportTimeouts.DEFAULT_RESEND_MILLIS, new WaitingTimes(SHORT_OVERDUE_MILLIS, 0L, SHORT_DROP_MILLIS)
    );

    /**
     * Holds the two started machines of a test.
     */
    private static final class Machines {
        private final @NotNull DemoLobby<InetSocketAddress> host;
        private final @NotNull DemoLobby<InetSocketAddress> joiner;

        private Machines(@NotNull DemoLobby<InetSocketAddress> host, @NotNull DemoLobby<InetSocketAddress> joiner) {
            this.host   = host;
            this.joiner = joiner;
        }

        private void poll() {
            try {
                this.host.poll();
                this.joiner.poll();
            } catch (IOException exception) {
                Assertions.fail(exception);
            }
        }
    }

    /**
     * Runs a test on two machines whose game started.
     */
    @FunctionalInterface
    private interface StartedTest {
        void run(@NotNull Machines machines) throws IOException;
    }

    private static void waitUntil(@NotNull BooleanSupplier condition, @NotNull Runnable round) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);

        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            round.run();
        }

        Assertions.assertTrue(condition.getAsBoolean(), "the machines did not get there in time");
    }

    private static void runStarted(@NotNull DemoNetworkSettings settings, @NotNull StartedTest test) throws IOException, ManifestException {
        try (DemoGameScenario scenario = new DemoGameScenario()) {
            DemoGames games = scenario.getGames();
            ModIdentity identity = DemoGameScenario.createIdentity();
            MapReference map = scenario.getMaps().requireReference(DemoMaps.ASHEN_FORD);
            EngineReplayFormat format = new EngineReplayFormat(identity, scenario.getContent().getOrders().getCommands(),
                                                               scenario.getContent().createSetupCodec());

            try (DemoLobby<InetSocketAddress> host = DemoLobby.host(settings, identity, games, "host", DemoLobby.createRoomName("host"), map,
                                                                    format, NetworkClock.SYSTEM, new DirectWorkService().getRoot());
                 DemoLobby<InetSocketAddress> joiner = DemoLobby.join(settings, identity, games, "joiner",
                                                                      host.getNetwork().getLocalAddress(), format, NetworkClock.SYSTEM,
                                                                      new DirectWorkService().getRoot())) {
                Machines machines = new Machines(host, joiner);

                waitUntil(() -> {
                    RoomMember local = joiner.getLobby().getLocalMember();

                    return local != null && local.getMapState() == LobbyMapState.PRESENT;
                }, machines::poll);

                joiner.getLobby().request(RoomChange.ready(true));
                host.getLobby().request(RoomChange.ready(true));
                waitUntil(host::isReadyToStart, machines::poll);
                host.start(ControllerKind.COMPUTER, SEED);
                waitUntil(() -> joiner.getNetworkGame().isStarted(), machines::poll);
                test.run(machines);
            }
        }
    }

    private static void runTick(@NotNull DemoLobby<?> room, int @NotNull [] ticks, int index) {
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


    @Test
    void the_first_tick_waits_until_every_machine_is_ready_and_chat_reaches_the_other_machine_during_play() throws IOException, ManifestException {
        runStarted(DemoNetworkSettings.ANY_PORTS, machines -> {
            DemoLobby<InetSocketAddress> host = machines.host;
            DemoLobby<InetSocketAddress> joiner = machines.joiner;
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

            DemoChat hostChat = host.createChat();
            DemoChat joinerChat = joiner.createChat();
            List<String> hostLines = new ArrayList<>();
            List<String> joinerLines = new ArrayList<>();

            hostChat.send("gl hf");

            Assertions.assertTrue(joinerChat.sendTo("HOST", "you too"), "a name matches in any case");
            Assertions.assertFalse(joinerChat.sendTo("joiner", "me"), "a member does not whisper to itself");
            Assertions.assertEquals("host: gl hf", hostChat.createLocalLine("gl hf"));

            waitUntil(() -> hostLines.size() == 1 && joinerLines.size() == 1, () -> {
                host.runTick();
                joiner.runTick();

                String hostLine = hostChat.receive();
                String joinerLine = joinerChat.receive();

                if (hostLine != null) {
                    hostLines.add(hostLine);
                }

                if (joinerLine != null) {
                    joinerLines.add(joinerLine);
                }
            });

            Assertions.assertEquals(List.of("joiner: you too"), hostLines);
            Assertions.assertEquals(List.of("host: gl hf"), joinerLines);
        });
    }

    @Test
    void a_machine_that_leaves_before_it_is_ready_no_longer_holds_the_first_tick() throws IOException, ManifestException {
        runStarted(DemoNetworkSettings.ANY_PORTS, machines -> {
            DemoLobby<InetSocketAddress> host = machines.host;
            DemoLobby<InetSocketAddress> joiner = machines.joiner;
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
    void a_machine_that_never_reports_it_is_ready_no_longer_holds_the_first_tick_after_the_drop_time() throws IOException, ManifestException {
        runStarted(DemoNetworkSettings.ANY_PORTS.withTimeouts(SHORT_TIMEOUTS), machines -> {
            DemoLobby<InetSocketAddress> host = machines.host;
            DemoLobby<InetSocketAddress> joiner = machines.joiner;
            PeerMessages<InetSocketAddress> hostMessages = host.getNetworkGame().getMessages();
            PeerMessages<InetSocketAddress> joinerMessages = joiner.getNetworkGame().getMessages();
            NetworkSession hostSession = host.getNetworkGame().getNetworkSession();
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
