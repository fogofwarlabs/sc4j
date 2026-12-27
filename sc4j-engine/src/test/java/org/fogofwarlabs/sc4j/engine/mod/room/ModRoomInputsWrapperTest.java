package org.fogofwarlabs.sc4j.engine.mod.room;

import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.file.GameRecording;
import org.fogofwarlabs.sc4j.engine.file.RecordingStart;
import org.fogofwarlabs.sc4j.engine.game.ControllerKind;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.lockstep.InMemoryLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.order.IssueOrderCommand;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.rollback.DelayChoice;
import org.fogofwarlabs.sc4j.engine.rollback.InputPrediction;
import org.fogofwarlabs.sc4j.engine.rollback.RollbackSession;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionInputsWrapper;
import org.fogofwarlabs.sc4j.engine.session.SessionRoster;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.simulation.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests a two-player tick-stamped network game of a mod's games on simulations the game created, each with a tick listener and a setup tick
 * before the rollback session takes it and a wrapper that passes the session's commands to the game through its own queue: in delay mode and
 * in rollback mode, with the second machine slower, both machines have the same state hash after every tick, record the same replay, which
 * plays back to the same state hashes, and detect no desync; the listeners added before the session hear its ticks.
 */
final class ModRoomInputsWrapperTest {
    private static final long SEED = 20261206L;
    private static final int CHECKPOINT_INTERVAL = 100;

    private static final int ORDER_TICK = 90;
    private static final int TICK_COUNT = 300;

    private static final int SLOW_PERIOD = 3;
    private static final int ROLLBACK_DELAY = 1;
    private static final int DELAY = 3;

    /**
     * Wraps the session's inputs in the game's own: the session prepares first, and at the command point its commands pass through a queue of
     * the wrapper to the game. It counts the runs of the ticks.
     */
    private static final class QueueingWrapper implements SessionInputsWrapper {
        private int runCount;

        private QueueingWrapper() {
            this.runCount = 0;
        }

        /**
         * Wraps the inputs of a session into the inputs the session's simulation runs.
         *
         * @param sessionInputs the inputs of the session
         * @return the inputs the simulation runs
         */
        @Override
        public @NotNull TickInputs wrap(@NotNull TickInputs sessionInputs) {
            LocalInputs queue = new LocalInputs();

            return new TickInputs() {
                @Override
                public void prepare(@NotNull Game game, int tick) {
                    sessionInputs.prepare(game, tick);
                    QueueingWrapper.this.runCount++;
                }

                @Override
                public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
                    sessionInputs.submitInputs(game, tick, queue);
                    queue.submitInputs(game, tick, sink);
                }
            };
        }
    }

    /**
     * Holds one machine of a game in this JVM: its person's player, the simulation the game created with its listener and setup tick, the
     * session on it with the game's wrapper, the recording, the state hash after the latest run of every tick and the setup ticks the listener
     * heard.
     */
    private static final class Machine implements TickListener {
        private final @NotNull Game game;
        private final @NotNull Player person;

        private final @NotNull Simulation simulation;
        private final @NotNull QueueingWrapper wrapper;
        private final @NotNull RollbackSession session;
        private final @NotNull GameRecording recording;

        private final @NotNull List<@NotNull Long> tickHashes;

        private int setupTicks;
        private boolean submitted;

        private Machine(@NotNull RoomGameScenario scenario, @NotNull Game game, @NotNull LockstepPeer peer,
                        @NotNull List<@NotNull LockstepPeer> peers, @NotNull InMemoryLockstepNetwork transports, @NotNull DelayChoice choice) {
            List<Player> peerPlayers = List.of(game.getPlayer(RoomGameScenario.FIRST_SLOT), game.getPlayer(RoomGameScenario.SECOND_SLOT));

            this.game   = game;
            this.person = peerPlayers.get(peer.getNumber());

            this.simulation = new Simulation(game);
            this.wrapper    = new QueueingWrapper();

            this.tickHashes = new ArrayList<>();

            this.setupTicks = 0;
            this.submitted  = false;

            this.simulation.addTickListener(this);
            this.simulation.setupTick();

            this.session   = new RollbackSession(this.simulation, this.wrapper, transports.getTransport(peer), scenario.getCommands(),
                                                 SessionRoster.of(peers, peerPlayers, peer), SessionRules.TICK_STAMPED_DEFAULTS,
                                                 RoomGameScenario.createFixedPolicy(choice), InputPrediction.NO_COMMANDS, null, null);
            this.recording = scenario.getReplayFormat().createRecording(RecordingStart.of(game), CHECKPOINT_INTERVAL);

            this.simulation.setRecorder(this.recording);
        }

        /**
         * Called after a setup tick ran, before the first tick ({@link Simulation#setupTick}). A setup tick never runs again; its effects are
         * submitted with the tick {@link TickEffects#SETUP_TICK}.
         *
         * @param game the game in its state after the setup tick
         */
        @Override
        public void onSetupTick(@NotNull Game game) {
            this.setupTicks++;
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

            if (tick < this.tickHashes.size()) {
                this.tickHashes.set(tick, hash);
            } else {
                this.tickHashes.add(hash);
            }
        }

        /**
         * Runs the next tick up to the last one; once the stamp tick reached the order tick the person sends a worker to scout. Past the last
         * tick the machine only brings its game up to date.
         */
        private void step(@NotNull RoomGameScenario scenario) {
            if (this.session.getTick() >= TICK_COUNT) {
                this.session.update();

                return;
            }

            if (!this.submitted && this.session.getStampTick() >= ORDER_TICK) {
                IssueOrderCommand command = scenario.createScoutOrder(this.game, this.person);

                Assertions.assertNotNull(command, "the person has a worker and the map another start location");

                this.session.getOutgoingSink().submit(this.person, scenario.getStandardCommands().getOrderCommand(), command);
                this.submitted = true;
            }

            this.session.runTick();
        }

        private boolean isDone() {
            return this.session.getTick() >= TICK_COUNT && this.session.isSettled();
        }
    }

    /**
     * Plays a game of two machines over the in-memory network up to the last tick, the second machine stepping once every
     * {@value #SLOW_PERIOD} rounds, and asserts that both played the same game.
     */
    private static @NotNull List<@NotNull Machine> play(@NotNull DelayChoice choice) throws IOException {
        RoomGameScenario scenario = new RoomGameScenario();
        List<LockstepPeer> peers = List.of(new LockstepPeer(0), new LockstepPeer(1));
        GameSetup setup = scenario.createNetworkSetup(peers, ControllerKind.COMPUTER, SEED);
        InMemoryLockstepNetwork transports = new InMemoryLockstepNetwork(peers);
        List<Machine> machines = new ArrayList<>();

        for (LockstepPeer peer : peers) {
            Machine machine = new Machine(scenario, scenario.createGame(setup), peer, peers, transports, choice);

            Assertions.assertSame(machine.simulation, machine.session.getSimulation(), "the session runs on the game's simulation");

            machines.add(machine);
        }

        int[] round = {0};

        RoomGameScenario.waitUntil(() -> machines.stream().allMatch(Machine::isDone), () -> {
            machines.get(0).step(scenario);

            if (round[0]++ % SLOW_PERIOD == 0) {
                machines.get(1).step(scenario);
            }
        });

        assertSameGame(scenario, machines.get(0), machines.get(1));

        return machines;
    }

    private static void assertSameGame(@NotNull RoomGameScenario scenario, @NotNull Machine first, @NotNull Machine second) throws IOException {
        byte[] firstReplay = first.recording.write();
        List<Long> playedBack = scenario.playBack(scenario.getReplayFormat().readPlayback(firstReplay));

        Assertions.assertEquals(TICK_COUNT, first.tickHashes.size(), "the listener added before the session hears every tick");
        Assertions.assertEquals(first.tickHashes, second.tickHashes, "the same state hash after every tick");
        Assertions.assertArrayEquals(firstReplay, second.recording.write(), "both machines record the same replay");
        Assertions.assertEquals(first.tickHashes, playedBack.subList(0, TICK_COUNT), "the replay plays the game back");

        for (Machine machine : List.of(first, second)) {
            Assertions.assertEquals(1, machine.setupTicks, "the setup tick ran on the game's simulation before the session");
            Assertions.assertEquals(0, machine.session.getHashExchange().getDesyncMonitor().getMismatchCount());
        }
    }


    @Test
    void two_machines_in_delay_mode_on_their_own_simulations_run_the_same_game() throws IOException {
        for (Machine machine : play(new DelayChoice(DELAY, InputMode.DELAY))) {
            Assertions.assertEquals(0, machine.session.getStatistics().getRollbackCount());
        }
    }

    @Test
    void two_machines_in_rollback_mode_on_their_own_simulations_run_the_same_game() throws IOException {
        Machine first = play(new DelayChoice(ROLLBACK_DELAY, InputMode.ROLLBACK)).getFirst();

        Assertions.assertTrue(first.session.getStatistics().getRollbackCount() > 0, "the faster machine rolls back");
        Assertions.assertTrue(first.wrapper.runCount > TICK_COUNT, "the ticks that run again run through the game's wrapper");
    }
}
