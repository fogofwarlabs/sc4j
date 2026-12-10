package org.fogofwarlabs.sc4j.demo.net;

import org.fogofwarlabs.sc4j.demo.game.DemoGameScenario;
import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.demo.map.DemoMaps;
import org.fogofwarlabs.sc4j.demo.order.DemoOrders;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.lockstep.InMemoryLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomMember;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.net.transport.SimulatedLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommand;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.rollback.*;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionKind;
import org.fogofwarlabs.sc4j.engine.session.SessionRoster;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.session.TickInputTransport;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Tests the demo's tick-stamped two-player games on a simulated network whose two directions have different latencies, with jitter and loss:
 * in delay mode, in rollback mode and with one machine in each mode, both machines confirm the state hashes and record the replay of a
 * reference game on a perfect network that waits for every input; with the engine's adaptive delay policy both play the same game, whose
 * replay plays back to its state hashes.
 */
final class DemoNetworkConditionsTest {
    private static final long SEED = 20261209L;
    private static final int CHECKPOINT_INTERVAL = 100;
    private static final int PERSON_COUNT = 2;

    private static final int ORDER_TICK = 90;
    private static final int TICK_COUNT = 300;
    private static final int COMMAND_COUNT = 2;

    private static final long ROUND_MILLIS = 10L;
    private static final long FIRST_LATENCY_MILLIS = 30L;
    private static final long SECOND_LATENCY_MILLIS = 90L;
    private static final long JITTER_MILLIS = 30L;
    private static final int LOSS_PERCENT = 10;
    private static final long LINK_SEED = 0x0D_2026_1209L;
    private static final int ROUND_LIMIT = 100_000;

    private static final int ROLLBACK_DELAY = 1;
    private static final int DELAY = 3;
    private static final int LONG_DELAY = 5;

    /**
     * Holds one machine of a game in this JVM: its person's player, its session and recording, and the state hash after the latest run of
     * every tick.
     */
    private static final class Machine {
        private final @NotNull Game game;
        private final @NotNull Player person;
        private final @NotNull RollbackSession session;
        private final @NotNull GameRecording recording;

        private final @NotNull List<@NotNull Long> tickHashes;

        private boolean ordered;

        private Machine(@NotNull Game game, @NotNull Player person, @NotNull RollbackSession session, @NotNull GameRecording recording) {
            this.game      = game;
            this.person    = person;
            this.session   = session;
            this.recording = recording;

            this.tickHashes = new ArrayList<>();

            this.ordered = false;

            session.getSimulation().setRecorder(recording);
            session.getSimulation().addTickListener((tickGame, tick) -> {
                long hash = tickGame.computeSharedStateHash();

                if (tick < this.tickHashes.size()) {
                    this.tickHashes.set(tick, hash);
                } else {
                    this.tickHashes.add(hash);
                }
            });
        }

        /**
         * Runs the next tick up to the last one; when the session stamps the order tick next, the person sends a worker to scout first. Past
         * the last tick the machine only brings its game up to date.
         */
        private void step(@NotNull DemoGames games, @NotNull DemoOrders orders) {
            if (this.session.getSimulation().getTick() >= TICK_COUNT) {
                this.session.update();

                return;
            }

            if (!this.ordered && this.session.getStampTick() >= ORDER_TICK) {
                IssueOrderCommand command = games.createScoutOrder(this.game, this.person);

                Assertions.assertNotNull(command, "the person has a worker and the map another start location");

                this.session.getOutgoingSink().submit(this.person, orders.getOrderCommand(), command);
                this.ordered = true;
            }

            this.session.runTick();
        }

        private boolean isDone() {
            return this.session.getSimulation().getTick() >= TICK_COUNT && this.session.isSettled();
        }
    }

    /**
     * Plays a game of two machines with their transports and delay policies up to the last tick: every round each machine steps once, then the
     * round action runs.
     */
    private static @NotNull List<@NotNull Machine> play(@NotNull DemoGameScenario scenario, @NotNull EngineReplayFormat format,
                                                        @NotNull List<@NotNull LockstepPeer> peers,
                                                        @NotNull Function<@NotNull LockstepPeer, @NotNull TickInputTransport> transports,
                                                        @NotNull List<@NotNull DelayPolicy> policies,
                                                        @NotNull Runnable round) throws IOException, ManifestException {
        DemoGames games = scenario.getGames();
        DemoOrders orders = scenario.getContent().getOrders();
        MapReference map = scenario.getMaps().requireReference(DemoMaps.ASHEN_FORD);
        RoomState room = DemoLobby.createRoom(map, PERSON_COUNT, DemoNetworkSettings.DEFAULT_TURN_RATE)
                                  .withJoined(new RoomMember(peers.get(0), "first"))
                                  .withJoined(new RoomMember(peers.get(1), "second"));
        GameSetup setup = games.createNetworkSetup(room, ControllerKind.COMPUTER, SEED);
        List<Machine> machines = new ArrayList<>();

        for (int index = 0; index < peers.size(); index++) {
            LockstepPeer peer = peers.get(index);
            int localSlot = index == 0 ? DemoGames.FIRST_SLOT : DemoGames.SECOND_SLOT;
            Game game = games.createGame(setup);
            List<Player> peerPlayers = List.of(game.getPlayer(DemoGames.FIRST_SLOT), game.getPlayer(DemoGames.SECOND_SLOT));
            SessionRoster roster = SessionRoster.of(peers, peerPlayers, peer);
            RollbackSession session = new RollbackSession(game, transports.apply(peer), orders.getCommands(), roster, SessionRules.TICK_STAMPED_DEFAULTS,
                                                          policies.get(index), InputPrediction.NO_COMMANDS, null, null);

            machines.add(new Machine(game, game.getPlayer(localSlot), session, format.createRecording(RecordingStart.of(game), CHECKPOINT_INTERVAL)));
        }

        int rounds = 0;

        while (!machines.stream().allMatch(Machine::isDone)) {
            for (Machine machine : machines) {
                machine.step(games, orders);
            }

            round.run();

            Assertions.assertTrue(++rounds < ROUND_LIMIT, "the machines stopped advancing");
        }

        return machines;
    }

    /**
     * Creates the simulated network of the two machines: the first one's datagrams take {@value #FIRST_LATENCY_MILLIS} ms, the second one's
     * {@value #SECOND_LATENCY_MILLIS} ms, both with jitter and loss.
     */
    private static @NotNull SimulatedLockstepNetwork createNetwork() {
        LockstepPeer first = new LockstepPeer(0);
        LockstepPeer second = new LockstepPeer(1);
        SimulatedLockstepNetwork network = new SimulatedLockstepNetwork(List.of(first, second), SessionKind.TICK_STAMPED, TransportTimeouts.DEFAULTS,
                                                                        LINK_SEED);

        network.setConditions(first, second, new LinkConditions(FIRST_LATENCY_MILLIS, JITTER_MILLIS, LOSS_PERCENT));
        network.setConditions(second, first, new LinkConditions(SECOND_LATENCY_MILLIS, JITTER_MILLIS, LOSS_PERCENT));

        return network;
    }

    private static @NotNull EngineReplayFormat createFormat(@NotNull DemoGameScenario scenario) throws IOException, ManifestException {
        return new EngineReplayFormat(DemoGameScenario.createIdentity(), scenario.getContent().getOrders().getCommands(),
                                      scenario.getContent().createSetupCodec());
    }

    private static @NotNull DelayPolicy createFixedPolicy(@NotNull DelayChoice choice) {
        return new DelayPolicy() {
            @Override
            public @NotNull DelayChoice chooseInitial(@NotNull SessionRules rules) {
                return choice;
            }

            @Override
            public @NotNull DelayChoice choose(@NotNull DelayContext context) {
                return choice;
            }
        };
    }


    @Test
    void two_machines_in_delay_mode_play_the_reference_game_over_uneven_lossy_links() throws IOException, ManifestException {
        this.assertReference(new DelayChoice(DELAY, InputMode.DELAY), new DelayChoice(LONG_DELAY, InputMode.DELAY));
    }

    @Test
    void two_machines_in_rollback_mode_roll_back_and_play_the_reference_game_over_uneven_lossy_links() throws IOException, ManifestException {
        List<Machine> machines = this.assertReference(new DelayChoice(ROLLBACK_DELAY, InputMode.ROLLBACK),
                                                      new DelayChoice(ROLLBACK_DELAY, InputMode.ROLLBACK));

        Assertions.assertTrue(machines.get(0).session.getStatistics().getRollbackCount() +
                              machines.get(1).session.getStatistics().getRollbackCount() > 0);
    }

    @Test
    void a_machine_in_rollback_mode_and_one_in_delay_mode_play_the_reference_game_over_uneven_lossy_links() throws IOException, ManifestException {
        List<Machine> machines = this.assertReference(new DelayChoice(ROLLBACK_DELAY, InputMode.ROLLBACK), new DelayChoice(DELAY, InputMode.DELAY));

        Assertions.assertEquals(0, machines.get(1).session.getStatistics().getRollbackCount());
    }

    @Test
    void two_machines_with_the_adaptive_delay_policy_play_the_same_game_over_uneven_lossy_links() throws IOException, ManifestException {
        try (DemoGameScenario scenario = new DemoGameScenario();
             SimulatedLockstepNetwork network = createNetwork()) {
            EngineReplayFormat format = createFormat(scenario);
            List<Machine> machines = play(scenario, format, network.getPeers(), network::getTransport,
                                          List.of(new AdaptiveDelayPolicy(), new AdaptiveDelayPolicy()), () -> network.advance(ROUND_MILLIS));
            byte[] replay = machines.getFirst().recording.write();
            List<Long> playedBack = scenario.playBack(format.readPlayback(replay)).getTickHashes();

            Assertions.assertEquals(machines.get(0).tickHashes, machines.get(1).tickHashes, "the same state hash after every tick");
            Assertions.assertArrayEquals(replay, machines.get(1).recording.write(), "both machines record the same replay");
            Assertions.assertEquals(COMMAND_COUNT, format.read(replay).getCommandCount(), "the scout orders of both people");
            Assertions.assertEquals(machines.get(0).tickHashes, playedBack.subList(0, TICK_COUNT), "the replay plays the game back");
            Assertions.assertTrue(network.getLostCount() > 0, "the links lose datagrams");

            for (Machine machine : machines) {
                Assertions.assertEquals(0, machine.session.getHashExchange().getDesyncMonitor().getMismatchCount());
            }
        }
    }


    /**
     * Plays a game with the given choices of the two machines over the simulated network and the reference game with the same delays in delay
     * mode over a perfect network, and asserts that both machines play and record the reference game.
     */
    private @NotNull List<@NotNull Machine> assertReference(@NotNull DelayChoice first, @NotNull DelayChoice second) throws IOException, ManifestException {
        try (DemoGameScenario scenario = new DemoGameScenario();
             SimulatedLockstepNetwork network = createNetwork()) {
            EngineReplayFormat format = createFormat(scenario);
            List<Machine> machines = play(scenario, format, network.getPeers(), network::getTransport,
                                          List.of(createFixedPolicy(first), createFixedPolicy(second)), () -> network.advance(ROUND_MILLIS));
            InMemoryLockstepNetwork perfect = new InMemoryLockstepNetwork(network.getPeers());
            List<DelayPolicy> referencePolicies = List.of(createFixedPolicy(new DelayChoice(first.getDelay(), InputMode.DELAY)),
                                                          createFixedPolicy(new DelayChoice(second.getDelay(), InputMode.DELAY)));
            List<Machine> reference = play(scenario, format, perfect.getPeers(), perfect::getTransport, referencePolicies, () -> {
            });
            byte[] referenceReplay = reference.getFirst().recording.write();

            Assertions.assertEquals(TICK_COUNT, reference.getFirst().tickHashes.size(), "a state hash after every tick");
            Assertions.assertEquals(COMMAND_COUNT, format.read(referenceReplay).getCommandCount(), "the scout orders of both people");
            Assertions.assertTrue(network.getLostCount() > 0, "the links lose datagrams");

            for (Machine machine : machines) {
                Assertions.assertEquals(reference.getFirst().tickHashes, machine.tickHashes, "the reference game's state hash after every tick");
                Assertions.assertArrayEquals(referenceReplay, machine.recording.write(), "the reference game's replay");
                Assertions.assertEquals(0, machine.session.getHashExchange().getDesyncMonitor().getMismatchCount());
            }

            return machines;
        }
    }
}
