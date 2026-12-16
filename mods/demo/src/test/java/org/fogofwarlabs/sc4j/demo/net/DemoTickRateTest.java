package org.fogofwarlabs.sc4j.demo.net;

import org.fogofwarlabs.sc4j.base.work.DirectWorkService;
import org.fogofwarlabs.sc4j.demo.game.DemoGameScenario;
import org.fogofwarlabs.sc4j.demo.game.DemoGames;
import org.fogofwarlabs.sc4j.demo.map.DemoMaps;
import org.fogofwarlabs.sc4j.demo.order.DemoOrders;
import org.fogofwarlabs.sc4j.demo.order.SetTickRateCommandType;
import org.fogofwarlabs.sc4j.demo.rules.DemoRules;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.*;
import org.fogofwarlabs.sc4j.engine.lockstep.InMemoryLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepSession;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomMember;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommand;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplay;
import org.fogofwarlabs.sc4j.engine.replay.EngineReplayFormat;
import org.fogofwarlabs.sc4j.engine.rollback.*;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.manifest.ManifestException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;

/**
 * Tests a tick rate change in the middle of the demo's two-player network games over the engine's in-memory network, in a turn-based game and
 * in a tick-stamped game in delay mode and in rollback mode, with the second machine slower: the person at the first machine changes the tick
 * duration with the demo's tick rate command ({@link SetTickRateCommandType}) while the person at the second one sends a worker to scout at
 * the same tick. Both machines change the tick rate at the same tick and keep it, have the same state hash after every tick, record the same
 * replay, which plays back to the same state hashes, and detect no desync; the delay policy of a tick-stamped game sees the changed tick rate,
 * and in rollback mode a rewind before the change brings back the earlier tick rate.
 */
final class DemoTickRateTest {
    private static final long SEED = 20261206L;
    private static final int CHECKPOINT_INTERVAL = 100;
    private static final int PERSON_COUNT = 2;

    private static final int CHANGE_TICK = 120;
    private static final int TICK_COUNT = 300;
    private static final int SLOW_MILLISECONDS = 2 * DemoRules.TICK_MILLISECONDS;

    private static final int SLOW_PERIOD = 3;
    private static final int ROLLBACK_DELAY = 1;
    private static final int DELAY = 3;
    private static final long WAIT_SECONDS = 120L;

    /**
     * Runs the delay policy of one fixed choice and records the tick rates it was asked at.
     */
    private static final class RecordingPolicy implements DelayPolicy {
        private final @NotNull DelayChoice choice;

        private final @NotNull List<@NotNull TickRate> changedRates;

        private @Nullable TickRate lastRate;

        private RecordingPolicy(@NotNull DelayChoice choice) {
            this.choice = choice;

            this.changedRates = new ArrayList<>();

            this.lastRate = null;
        }

        /**
         * Chooses the delay and the mode for the local inputs from the first tick on, before anything is measured.
         *
         * @param rules the session's rules
         * @return the choice
         */
        @Override
        public @NotNull DelayChoice chooseInitial(@NotNull SessionRules rules) {
            return this.choice;
        }

        /**
         * Chooses the delay and the mode for the local inputs from the context's tick on.
         *
         * @param context what the session measured, with the current choice
         * @return the choice, the current one to keep it
         */
        @Override
        public @NotNull DelayChoice choose(@NotNull DelayContext context) {
            if (context.isTickRateChanged()) {
                this.changedRates.add(context.getTickRate());
            }

            this.lastRate = context.getTickRate();

            return this.choice;
        }
    }

    /**
     * Holds one machine of a game in this JVM: its network session, game session and recording, and the state hash and tick duration after
     * the latest run of every tick, how often each tick ran and the restores that changed the tick rate.
     */
    private static final class Machine implements TickListener {
        private final @NotNull Game game;
        private final @NotNull NetworkSession network;
        private final @NotNull GameSession session;
        private final @NotNull GameRecording recording;
        private final @NotNull IntSupplier stampTick;
        private final @Nullable RecordingPolicy policy;

        private final @NotNull List<@NotNull Long> tickHashes;
        private final @NotNull List<@NotNull Integer> tickMilliseconds;
        private final @NotNull List<@NotNull Integer> tickRuns;

        private int presentMilliseconds;
        private int rateRestores;
        private int restoreMismatches;
        private boolean submitted;

        private Machine(@NotNull Game game, @NotNull NetworkSession network, @NotNull GameSession session, @NotNull GameRecording recording,
                        @NotNull IntSupplier stampTick, @Nullable RecordingPolicy policy) {
            this.game      = game;
            this.network   = network;
            this.session   = session;
            this.recording = recording;
            this.stampTick = stampTick;
            this.policy    = policy;

            this.tickHashes       = new ArrayList<>();
            this.tickMilliseconds = new ArrayList<>();
            this.tickRuns         = new ArrayList<>();

            this.presentMilliseconds = game.getClock().getTickRate().getMilliseconds();
            this.rateRestores        = 0;
            this.restoreMismatches   = 0;
            this.submitted           = false;

            session.getSimulation().addTickListener(this);
        }

        /**
         * Called after a tick ran, for the first time or again after a restore.
         *
         * @param game the game in its state after the tick
         * @param tick the tick, {@code 0} for the first
         */
        @Override
        public void onTick(@NotNull Game game, int tick) {
            long hash = game.computeStateHash();
            int milliseconds = game.getClock().getTickRate().getMilliseconds();

            if (tick < this.tickHashes.size()) {
                this.tickHashes.set(tick, hash);
                this.tickMilliseconds.set(tick, milliseconds);
                this.tickRuns.set(tick, this.tickRuns.get(tick) + 1);
            } else {
                this.tickHashes.add(hash);
                this.tickMilliseconds.add(milliseconds);
                this.tickRuns.add(1);
            }

            this.presentMilliseconds = milliseconds;
        }

        /**
         * Counts the restores that brought back another tick rate than the present one, and those whose tick rate is not the one the tick
         * before the restored one left.
         *
         * @param game the game in its restored state
         * @param tick the tick that runs next
         */
        @Override
        public void onRestore(@NotNull Game game, int tick) {
            int milliseconds = game.getClock().getTickRate().getMilliseconds();

            if (milliseconds != this.presentMilliseconds) {
                this.rateRestores++;
            }

            if (tick > 0 && tick <= this.tickMilliseconds.size() && milliseconds != this.tickMilliseconds.get(tick - 1)) {
                this.restoreMismatches++;
            }

            this.presentMilliseconds = milliseconds;
        }

        /**
         * Runs the next tick up to the last one; once the stamp tick reached the change tick the person at the first machine changes the tick
         * rate and the person at the second one sends a worker to scout. Past the last tick the machine only brings its game up to date.
         */
        private void step(@NotNull DemoGames games, @NotNull DemoOrders orders) {
            if (this.network.getSimulation().getTick() >= TICK_COUNT) {
                this.network.update();

                return;
            }

            Player person = this.session.getLocalPlayer();
            CommandSink sink = this.session.getCommandSink();

            if (!this.submitted && this.stampTick.getAsInt() >= CHANGE_TICK && person != null && sink != null) {
                if (person.getIndex() == DemoGames.FIRST_SLOT) {
                    sink.submit(person, orders.getTickRateCommand(), orders.getTickRateCommand().create(SLOW_MILLISECONDS));
                } else {
                    IssueOrderCommand command = games.createScoutOrder(this.game, person);

                    Assertions.assertNotNull(command, "the person has a worker and the map another start location");

                    sink.submit(person, orders.getOrderCommand(), command);
                }

                this.submitted = true;
            }

            this.session.runTick();
        }

        private boolean isDone() {
            return this.network.getSimulation().getTick() >= TICK_COUNT && this.network.isSettled();
        }
    }

    /**
     * Plays a game of two machines over the in-memory network up to the last tick, the second machine stepping once every
     * {@value #SLOW_PERIOD} rounds, and asserts that both played the same game with the tick rate change at the same tick.
     */
    private static @NotNull List<@NotNull Machine> play(@NotNull DemoGameScenario scenario, @NotNull SessionKind kind, @NotNull InputMode mode) throws IOException,
                                                                                                                                                       ManifestException {
        DemoGames games = scenario.getGames();
        DemoOrders orders = scenario.getContent().getOrders();
        MapReference map = scenario.getMaps().requireReference(DemoMaps.ASHEN_FORD);
        EngineReplayFormat format = new EngineReplayFormat(DemoGameScenario.createIdentity(), orders.getCommands(),
                                                           scenario.getContent().createSetupCodec());
        List<LockstepPeer> peers = List.of(new LockstepPeer(0), new LockstepPeer(1));
        RoomState room = DemoLobby.createRoom(map, PERSON_COUNT, DemoNetworkSettings.DEFAULT_TURN_RATE)
                                  .withJoined(new RoomMember(peers.get(0), "first"))
                                  .withJoined(new RoomMember(peers.get(1), "second"));
        GameSetup setup = games.createNetworkSetup(room, ControllerKind.COMPUTER, SEED);
        InMemoryLockstepNetwork transports = new InMemoryLockstepNetwork(peers);
        List<Machine> machines = new ArrayList<>();

        for (LockstepPeer peer : peers) {
            Game game = games.createGame(setup);
            List<Player> peerPlayers = List.of(game.getPlayer(DemoGames.FIRST_SLOT), game.getPlayer(DemoGames.SECOND_SLOT));
            SessionRoster roster = SessionRoster.of(peers, peerPlayers, peer);
            NetworkSession network;
            IntSupplier stampTick;
            RecordingPolicy policy;

            if (kind == SessionKind.TURN_BASED) {
                network   = new LockstepSession(game, transports.getTransport(peer), orders.getCommands(), roster,
                                                DemoNetworkSettings.ANY_PORTS.getSchedule(), null, null);
                stampTick = () -> game.getClock().getGameTime();
                policy    = null;
            } else {
                RecordingPolicy fixed = new RecordingPolicy(new DelayChoice(mode == InputMode.ROLLBACK ? ROLLBACK_DELAY : DELAY, mode));
                RollbackSession rollback = new RollbackSession(game, transports.getTransport(peer), orders.getCommands(), roster,
                                                               SessionRules.TICK_STAMPED_DEFAULTS, fixed, InputPrediction.NO_COMMANDS, null, null);

                network   = rollback;
                stampTick = rollback::getStampTick;
                policy    = fixed;
            }

            GameSession session = SessionFactory.createNetwork(new DirectWorkService().getRoot(), network,
                                                               orders.getCommands(), peerPlayers.get(peer.getNumber()));
            GameRecording recording = format.createRecording(RecordingStart.of(game), CHECKPOINT_INTERVAL);

            Assertions.assertEquals(DemoRules.TICK_RATE, game.getClock().getTickRate(), "the game starts at the demo's tick rate");

            session.getSimulation().setRecorder(recording);
            machines.add(new Machine(game, network, session, recording, stampTick, policy));
        }

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        int round = 0;

        while (!machines.stream().allMatch(Machine::isDone) && System.nanoTime() < deadline) {
            machines.get(0).step(games, orders);

            if (round % SLOW_PERIOD == 0) {
                machines.get(1).step(games, orders);
            }

            round++;
        }

        Assertions.assertTrue(machines.stream().allMatch(Machine::isDone), "the machines did not get there in time");
        assertSameGame(scenario, format, machines.get(0), machines.get(1));

        return machines;
    }

    private static void assertSameGame(@NotNull DemoGameScenario scenario, @NotNull EngineReplayFormat format,
                                       @NotNull Machine first, @NotNull Machine second) throws IOException {
        byte[] firstReplay = first.recording.write();
        EngineReplay replay = format.read(firstReplay);
        List<Long> playedBack = scenario.playBack(format.readPlayback(firstReplay)).getTickHashes();
        int changeTick = first.tickMilliseconds.indexOf(SLOW_MILLISECONDS);

        Assertions.assertEquals(TICK_COUNT, first.tickHashes.size(), "a state hash after every tick");
        Assertions.assertEquals(first.tickHashes, second.tickHashes, "the same state hash after every tick");
        Assertions.assertEquals(first.tickMilliseconds, second.tickMilliseconds, "the same tick rate after every tick");
        Assertions.assertTrue(changeTick >= CHANGE_TICK, "the tick rate changes at tick " + changeTick);
        Assertions.assertEquals(Collections.nCopies(changeTick, DemoRules.TICK_MILLISECONDS), first.tickMilliseconds.subList(0, changeTick),
                                "the start tick rate up to the change");
        Assertions.assertEquals(Collections.nCopies(TICK_COUNT - changeTick, SLOW_MILLISECONDS),
                                first.tickMilliseconds.subList(changeTick, TICK_COUNT), "the new tick rate from the change on");
        Assertions.assertArrayEquals(firstReplay, second.recording.write(), "both machines record the same replay");
        Assertions.assertEquals(PERSON_COUNT, replay.getCommandCount(), "the tick rate change and the scout order");
        Assertions.assertEquals(first.tickHashes, playedBack.subList(0, TICK_COUNT), "the replay plays the game back");

        for (Machine machine : List.of(first, second)) {
            Assertions.assertEquals(SLOW_MILLISECONDS, machine.game.getClock().getTickRate().getMilliseconds());
            Assertions.assertEquals(0, machine.restoreMismatches, "a restore brings back the tick rate the tick before it left");
            Assertions.assertEquals(0, machine.network.getHashExchange().getDesyncMonitor().getMismatchCount());
        }
    }

    private static void assertPolicySawTheChange(@NotNull Machine machine) {
        RecordingPolicy policy = machine.policy;

        Assertions.assertNotNull(policy);
        Assertions.assertTrue(policy.changedRates.contains(TickRate.ofMilliseconds(SLOW_MILLISECONDS)), "the delay policy sees the change");
        Assertions.assertEquals(TickRate.ofMilliseconds(SLOW_MILLISECONDS), policy.lastRate);
    }


    @Test
    void a_tick_rate_change_in_a_turn_based_game_runs_at_the_same_tick_on_both_machines() throws IOException, ManifestException {
        try (DemoGameScenario scenario = new DemoGameScenario()) {
            List<Machine> machines = play(scenario, SessionKind.TURN_BASED, InputMode.DELAY);

            Assertions.assertEquals(0, machines.get(0).network.getStatistics().getRollbackCount());
        }
    }

    @Test
    void a_tick_rate_change_in_a_tick_stamped_game_in_delay_mode_runs_at_the_same_tick_on_both_machines() throws IOException, ManifestException {
        try (DemoGameScenario scenario = new DemoGameScenario()) {
            List<Machine> machines = play(scenario, SessionKind.TICK_STAMPED, InputMode.DELAY);

            for (Machine machine : machines) {
                Assertions.assertEquals(0, machine.network.getStatistics().getRollbackCount());
                assertPolicySawTheChange(machine);
            }
        }
    }

    @Test
    void a_tick_rate_change_in_a_tick_stamped_game_in_rollback_mode_comes_back_after_a_rewind() throws IOException, ManifestException {
        try (DemoGameScenario scenario = new DemoGameScenario()) {
            List<Machine> machines = play(scenario, SessionKind.TICK_STAMPED, InputMode.ROLLBACK);
            Machine first = machines.get(0);
            int changeTick = first.tickMilliseconds.indexOf(SLOW_MILLISECONDS);

            Assertions.assertTrue(first.network.getStatistics().getRollbackCount() > 0, "the faster machine rolls back");
            Assertions.assertTrue(first.rateRestores > 0, "a rewind before the change brings back the earlier tick rate");
            Assertions.assertTrue(first.tickRuns.get(changeTick) > 1, "the tick of the change ran again after a rewind");

            for (Machine machine : machines) {
                assertPolicySawTheChange(machine);
            }
        }
    }
}
