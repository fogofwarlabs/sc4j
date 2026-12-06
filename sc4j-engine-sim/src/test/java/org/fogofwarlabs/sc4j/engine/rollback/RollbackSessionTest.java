package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.base.log.LogLevel;
import org.fogofwarlabs.sc4j.base.log.LogSink;
import org.fogofwarlabs.sc4j.base.log.Logging;
import org.fogofwarlabs.sc4j.engine.command.CommandSink;
import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.system.GameSystem;
import org.fogofwarlabs.sc4j.engine.game.system.SystemKey;
import org.fogofwarlabs.sc4j.engine.lockstep.InMemoryLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepGameScenario;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.ReplayRecorder;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionLoop;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.session.SessionStatistics;
import org.fogofwarlabs.sc4j.engine.simulation.LocalInputs;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickInputs;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.fogofwarlabs.sc4j.engine.state.snapshot.SnapshotContributor;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotReader;
import org.fogofwarlabs.sc4j.engine.state.snapshot.StateSnapshotWriter;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Tests the rollback session over the in-memory transport: machines that predict while the others run behind roll back and reach the same
 * confirmed state hashes and replay as a reference run that waits for every input, also with mixed modes and delays, and with snapshots less
 * often than every tick, which rewinds from older snapshots, also with an interval changed while the game runs, with a state hash less often
 * than every tick and with restores checked against the captured state hashes; a delay change never stamps an input before one already sent
 * and fills the ticks it skips with empty inputs; an altered game is reported as a desync by every participant; a participant that leaves is
 * reported at the same tick by every other one; the effects of ticks that run again are skipped as duplicates or cancelled. Sessions on
 * simulations the test created, with a loop of their own around the session's inputs, reach the confirmed hashes and replay of the direct
 * loop, and a loop that hands a tick's inputs over without their prepare or twice is refused; a game that cannot snapshot runs in delay mode
 * whatever its policy chooses. The choices and the departures are logged at INFO.
 */
final class RollbackSessionTest {
    private static final int FRAME_COUNT = 600;
    private static final int FIRST_ORDER_TICK = 40;
    private static final int SECOND_ORDER_TICK = 300;
    private static final int THIRD_ORDER_TICK = 420;

    private static final int ALTER_TICK = 200;
    private static final int LEAVE_TICK = 350;
    private static final int LEAVE_REASON = 7;

    private static final int SLOW_PERIOD = 3;
    private static final int ROLLBACK_DELAY = 1;
    private static final int DELAY = 3;
    private static final int SHORT_DELAY = 2;
    private static final int LONG_DELAY = 5;

    private static final int LONG_DELAY_TICK = 50;
    private static final int SHORT_DELAY_TICK = 100;
    private static final int LAST_ORDER_TICK = 110;
    private static final int DELAY_CHANGE_TICKS = 150;

    private static final int EFFECTS_PER_TICK = 2;
    private static final int GUARD_ROUNDS = 10;

    private static final int SNAPSHOT_INTERVAL = 4;
    private static final int LONG_SNAPSHOT_INTERVAL = 11;
    private static final int SPARSE_HASH_INTERVAL = 3;
    private static final int SLOW_MACHINE = 2;
    private static final int LONG_INTERVAL_TICK = 150;
    private static final int SHORT_INTERVAL_TICK = 300;

    private static final @NotNull SystemKey<UnsnapshotSystem> UNSNAPSHOT = SystemKey.of("unsnapshot", UnsnapshotSystem.class);

    /**
     * Records the tick of every command of the confirmed ticks.
     */
    private static final class CommandTickRecorder implements TickRecorder {
        private final @NotNull List<@NotNull Integer> commandTicks;
        private int tickCount;

        private CommandTickRecorder() {
            this.commandTicks = new ArrayList<>();
            this.tickCount    = 0;
        }

        @Override
        public void recordTick(int tick, @NotNull LongSupplier tickHash) {
            Assertions.assertEquals(this.tickCount, tick, "every tick is recorded once, in order");

            this.tickCount++;
        }

        @Override
        public <C> void submit(@NotNull Player player, @NotNull CommandType<C> type, @NotNull C command) {
            this.commandTicks.add(this.tickCount - 1);
        }
    }

    /**
     * Submits two effects per tick: one whose kind is the game's state hash after the tick, which a tick that runs again with another input
     * changes, and one whose kind is the game's player count, which no input changes.
     */
    private static final class StateEffects implements TickListener {
        private final @NotNull RollbackSession session;

        private StateEffects(@NotNull RollbackSession session) {
            this.session = session;
        }

        @Override
        public void onTick(@NotNull Game game, int tick) {
            this.session.getSimulation().getEffects().submit(tick, "state", game.computeStateHash(), () -> {
            });
            this.session.getSimulation().getEffects().submit(tick, "players", game.getPlayerCount(), () -> {
            });
        }
    }

    /**
     * Runs the session's inputs inside a loop of its own: it counts the prepares and hand-overs of every run of a tick and passes the session's
     * commands through a queue of its own to the simulation's sink at the command point.
     */
    private static final class QueueingLoop implements SessionLoop {
        private int prepareCount;
        private int submitCount;

        private QueueingLoop() {
            this.prepareCount = 0;
            this.submitCount  = 0;
        }

        @Override
        public @NotNull TickInputs wrap(@NotNull TickInputs sessionInputs) {
            LocalInputs queue = new LocalInputs();

            return new TickInputs() {
                @Override
                public void prepare(@NotNull Game game, int tick) {
                    sessionInputs.prepare(game, tick);
                    QueueingLoop.this.prepareCount++;
                }

                @Override
                public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
                    sessionInputs.submitInputs(game, tick, queue);
                    queue.submitInputs(game, tick, sink);
                    QueueingLoop.this.submitCount++;
                }
            };
        }
    }

    /**
     * Keeps state that has no snapshot form in its game, so that the game cannot snapshot; it hashes nothing.
     */
    private static final class UnsnapshotSystem implements GameSystem, SnapshotContributor {
        @Override
        public void attach(@NotNull Game game) {
        }

        @Override
        public boolean canSnapshot() {
            return false;
        }

        @Override
        public void writeSnapshot(@NotNull StateSnapshotWriter writer) {
            Assertions.fail("The system has no snapshot form.");
        }

        @Override
        public void readSnapshot(@NotNull StateSnapshotReader reader) {
            Assertions.fail("The system has no snapshot form.");
        }
    }

    /**
     * Keeps the INFO lines written while it is attached to the logging.
     */
    private static final class InfoLines implements LogSink, AutoCloseable {
        private static @NotNull InfoLines attach() {
            InfoLines lines = new InfoLines();

            Logging.addSink(lines);

            return lines;
        }

        private final @NotNull List<@NotNull String> lines;

        private InfoLines() {
            this.lines = new ArrayList<>();
        }

        @Override
        public void write(@NotNull LogLevel level, @NotNull String line) {
            if (level == LogLevel.INFO) {
                this.lines.add(line);
            }
        }

        private boolean contains(@NotNull String message) {
            return this.lines.stream().anyMatch(line -> line.endsWith(message));
        }

        @Override
        public void close() {
            Logging.removeSink(this);
        }
    }

    private final @NotNull RollbackGameScenario scenario;

    RollbackSessionTest() {
        this.scenario = new RollbackGameScenario();
    }

    @Test
    void a_machine_that_predicts_rolls_back_and_reaches_the_confirmed_hashes_of_the_reference_run() throws IOException {
        List<RollbackGameScenario.Machine> machines = this.createMachines(new int[]{ROLLBACK_DELAY, ROLLBACK_DELAY},
                                                                          new InputMode[]{InputMode.ROLLBACK, InputMode.ROLLBACK});
        List<ReplayRecorder> recorders = List.of(this.scenario.record(machines.get(0), FRAME_COUNT),
                                                 this.scenario.record(machines.get(1), FRAME_COUNT));

        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> machine == 0 || round % SLOW_PERIOD == 0, () -> {
        });

        List<Long> reference = this.runReference(new int[]{ROLLBACK_DELAY, ROLLBACK_DELAY});

        Assertions.assertEquals(reference, machines.get(0).getConfirmedHashes().subList(0, FRAME_COUNT));
        Assertions.assertEquals(reference, machines.get(1).getConfirmedHashes().subList(0, FRAME_COUNT));
        Assertions.assertTrue(machines.get(0).getSession().getStatistics().getRollbackCount() > 0);
        Assertions.assertTrue(machines.get(0).getSession().getStatistics().getResimulatedTicks() > 0);
        Assertions.assertTrue(machines.get(0).getSession().getStatistics().getHeldTicks() > 0);
        Assertions.assertEquals(0, machines.get(0).getSession().getHashExchange().getDesyncMonitor().getMismatchCount());
        Assertions.assertEquals(0, machines.get(1).getSession().getHashExchange().getDesyncMonitor().getMismatchCount());
        this.assertSameReplays(recorders);
    }

    @Test
    void mixed_modes_and_delays_reach_the_confirmed_hashes_of_the_reference_run() throws IOException {
        int[] delays = {ROLLBACK_DELAY, DELAY, 0};
        List<RollbackGameScenario.Machine> machines = this.createMachines(delays,
                                                                          new InputMode[]{InputMode.ROLLBACK, InputMode.DELAY, InputMode.ROLLBACK});
        List<ReplayRecorder> recorders = List.of(this.scenario.record(machines.get(0), FRAME_COUNT),
                                                 this.scenario.record(machines.get(1), FRAME_COUNT),
                                                 this.scenario.record(machines.get(2), FRAME_COUNT));

        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> machine != 1 || round % SLOW_PERIOD == 0, () -> {
        });

        List<Long> reference = this.runReference(delays);

        for (RollbackGameScenario.Machine machine : machines) {
            Assertions.assertEquals(reference, machine.getConfirmedHashes().subList(0, FRAME_COUNT));
            Assertions.assertEquals(0, machine.getSession().getHashExchange().getDesyncMonitor().getMismatchCount());
        }

        Assertions.assertTrue(machines.get(0).getSession().getStatistics().getRollbackCount() +
                              machines.get(2).getSession().getStatistics().getRollbackCount() > 0);
        Assertions.assertEquals(0, machines.get(1).getSession().getStatistics().getRollbackCount());
        this.assertSameReplays(recorders);
    }

    @Test
    void machines_that_roll_back_from_older_snapshots_reach_the_confirmed_hashes_of_the_reference_run() throws IOException {
        int[] delays = {ROLLBACK_DELAY, ROLLBACK_DELAY, ROLLBACK_DELAY};
        InputMode[] modes = {InputMode.ROLLBACK, InputMode.ROLLBACK, InputMode.ROLLBACK};
        List<RollbackGameScenario.Machine> dense = this.createMachines(RollbackGameScenario.RULES, delays, modes);
        List<RollbackGameScenario.Machine> sparse = this.createSparseMachines(RollbackGameScenario.RULES, delays, modes);
        List<ReplayRecorder> recorders = new ArrayList<>();

        for (RollbackGameScenario.Machine machine : sparse) {
            recorders.add(this.scenario.record(machine, FRAME_COUNT));
        }

        RollbackGameScenario.run(dense, FRAME_COUNT, (round, machine) -> machine != SLOW_MACHINE || round % SLOW_PERIOD == 0, () -> {
        });
        RollbackGameScenario.run(sparse, FRAME_COUNT, (round, machine) -> machine != SLOW_MACHINE || round % SLOW_PERIOD == 0, () -> {
        });

        List<Long> reference = this.runReference(delays);

        for (int index = 0; index < sparse.size(); index++) {
            RollbackSession session = sparse.get(index).getSession();

            Assertions.assertEquals(reference, sparse.get(index).getConfirmedHashes().subList(0, FRAME_COUNT), "machine " + index);
            Assertions.assertEquals(0, session.getHashExchange().getDesyncMonitor().getMismatchCount(), "machine " + index);
        }

        for (int index = 0; index < SLOW_MACHINE; index++) {
            SessionStatistics denseStatistics = dense.get(index).getSession().getStatistics();
            SessionStatistics sparseStatistics = sparse.get(index).getSession().getStatistics();

            Assertions.assertTrue(sparseStatistics.getRollbackCount() > 0, "machine " + index);
            Assertions.assertTrue(sparseStatistics.getResimulatedTicks() > denseStatistics.getResimulatedTicks(),
                                  "machine " + index + " runs the ticks from an older snapshot again");
        }

        Assertions.assertEquals(RollbackGameScenario.MAXIMUM_ROLLBACK_TICKS + LONG_SNAPSHOT_INTERVAL - 1,
                                sparse.get(1).getSession().getResimulationBudget());
        this.assertSameReplays(recorders);
    }

    @Test
    void a_snapshot_interval_changed_mid_game_reaches_the_confirmed_hashes_of_the_reference_run() throws IOException {
        int[] delays = {ROLLBACK_DELAY, ROLLBACK_DELAY, ROLLBACK_DELAY};
        InputMode[] modes = {InputMode.ROLLBACK, InputMode.ROLLBACK, InputMode.ROLLBACK};
        List<RollbackGameScenario.Machine> machines = this.createMachines(RollbackGameScenario.RULES, delays, modes);
        RollbackSession changing = machines.getFirst().getSession();
        List<ReplayRecorder> recorders = new ArrayList<>();
        int[] changes = {0};

        for (RollbackGameScenario.Machine machine : machines) {
            recorders.add(this.scenario.record(machine, FRAME_COUNT));
        }

        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> machine != SLOW_MACHINE || round % SLOW_PERIOD == 0, () -> {
            if (changes[0] == 0 && changing.getTick() >= LONG_INTERVAL_TICK) {
                changing.setSnapshotInterval(LONG_SNAPSHOT_INTERVAL);
                changes[0]++;
            } else if (changes[0] == 1 && changing.getTick() >= SHORT_INTERVAL_TICK) {
                changing.setSnapshotInterval(Timeline.DEFAULT_SNAPSHOT_INTERVAL);
                changes[0]++;
            }
        });

        List<Long> reference = this.runReference(delays);

        for (int index = 0; index < machines.size(); index++) {
            RollbackSession session = machines.get(index).getSession();

            Assertions.assertEquals(reference, machines.get(index).getConfirmedHashes().subList(0, FRAME_COUNT), "machine " + index);
            Assertions.assertEquals(0, session.getHashExchange().getDesyncMonitor().getMismatchCount(), "machine " + index);
        }

        Assertions.assertEquals(2, changes[0], "the interval changes to the longer one and back while the game runs");
        Assertions.assertTrue(changing.getStatistics().getRollbackCount() > 0);
        Assertions.assertEquals(Timeline.DEFAULT_SNAPSHOT_INTERVAL, changing.getSnapshotInterval());
        Assertions.assertEquals(RollbackGameScenario.MAXIMUM_ROLLBACK_TICKS, changing.getResimulationBudget());
        this.assertSameReplays(recorders);
    }

    @Test
    void sparse_snapshots_and_hashes_reach_the_confirmed_hashes_and_replay_of_a_snapshot_before_every_tick() throws IOException {
        SessionRules rules = SessionRules.tickStamped(RollbackGameScenario.MAXIMUM_DELAY, EnumSet.allOf(InputMode.class),
                                                      RollbackGameScenario.MAXIMUM_ROLLBACK_TICKS, SPARSE_HASH_INTERVAL);
        int hashCount = FRAME_COUNT / SPARSE_HASH_INTERVAL;
        int[] delays = {ROLLBACK_DELAY, ROLLBACK_DELAY, ROLLBACK_DELAY};
        InputMode[] modes = {InputMode.ROLLBACK, InputMode.ROLLBACK, InputMode.ROLLBACK};
        List<RollbackGameScenario.Machine> dense = this.createMachines(rules, delays, modes);
        List<RollbackGameScenario.Machine> sparse = this.createSparseMachines(rules, delays, modes);
        List<RollbackGameScenario.Machine> machines = new ArrayList<>(dense);
        List<ReplayRecorder> recorders = new ArrayList<>();

        machines.addAll(sparse);

        for (RollbackGameScenario.Machine machine : machines) {
            recorders.add(this.scenario.record(machine, FRAME_COUNT));
        }

        RollbackGameScenario.run(dense, hashCount, (round, machine) -> machine != SLOW_MACHINE || round % SLOW_PERIOD == 0, () -> {
        });
        RollbackGameScenario.run(sparse, hashCount, (round, machine) -> machine != SLOW_MACHINE || round % SLOW_PERIOD == 0, () -> {
        });

        List<Long> hashes = dense.getFirst().getConfirmedHashes().subList(0, hashCount);

        for (int index = 0; index < machines.size(); index++) {
            RollbackSession session = machines.get(index).getSession();

            Assertions.assertEquals(hashes, machines.get(index).getConfirmedHashes().subList(0, hashCount), "machine " + index);
            Assertions.assertEquals(0, session.getHashExchange().getDesyncMonitor().getMismatchCount(), "machine " + index);
        }

        Assertions.assertTrue(sparse.getFirst().getSession().getStatistics().getRollbackCount() > 0);
        this.assertSameReplays(recorders);
    }

    @Test
    void machines_that_check_their_restores_reach_the_confirmed_hashes_and_replay_of_the_reference_run() throws IOException {
        int[] delays = {ROLLBACK_DELAY, ROLLBACK_DELAY, ROLLBACK_DELAY};
        InputMode[] modes = {InputMode.ROLLBACK, InputMode.ROLLBACK, InputMode.ROLLBACK};
        List<RollbackGameScenario.Machine> machines = this.createSparseMachines(RollbackGameScenario.RULES, delays, modes);
        List<ReplayRecorder> recorders = new ArrayList<>();

        for (int index = 0; index < SLOW_MACHINE; index++) {
            machines.get(index).getSession().setRestoreChecked(true);
        }

        for (RollbackGameScenario.Machine machine : machines) {
            recorders.add(this.scenario.record(machine, FRAME_COUNT));
        }

        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> machine != SLOW_MACHINE || round % SLOW_PERIOD == 0, () -> {
        });

        List<Long> reference = this.runReference(delays);

        for (int index = 0; index < machines.size(); index++) {
            RollbackSession session = machines.get(index).getSession();

            Assertions.assertEquals(reference, machines.get(index).getConfirmedHashes().subList(0, FRAME_COUNT), "machine " + index);
            Assertions.assertEquals(0, session.getHashExchange().getDesyncMonitor().getMismatchCount(), "machine " + index);
            Assertions.assertEquals(index < SLOW_MACHINE, session.isRestoreChecked(), "machine " + index);
        }

        for (int index = 0; index < SLOW_MACHINE; index++) {
            Assertions.assertTrue(machines.get(index).getSession().getStatistics().getRollbackCount() > 0, "machine " + index + " checked a restore");
        }

        this.assertSameReplays(recorders);
    }

    @Test
    void a_delay_change_never_stamps_before_a_sent_input_and_sends_the_skipped_ticks_empty() throws IOException {
        LockstepPeer peer = new LockstepPeer(0);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(peer));
        DelayPolicy policy = new DelayPolicy() {
            @Override
            public @NotNull DelayChoice chooseInitial(@NotNull SessionRules rules) {
                return new DelayChoice(SHORT_DELAY, InputMode.DELAY);
            }

            @Override
            public @NotNull DelayChoice choose(@NotNull DelayContext context) {
                int tick = context.getTick();
                int delay = tick < LONG_DELAY_TICK ? SHORT_DELAY : tick < SHORT_DELAY_TICK ? LONG_DELAY : ROLLBACK_DELAY;

                return new DelayChoice(delay, InputMode.DELAY);
            }
        };
        RollbackGameScenario.Machine machine = this.scenario.createMachine(peer, network.getTransport(peer), RollbackGameScenario.RULES, policy,
                                                                           LONG_DELAY_TICK - 1, LONG_DELAY_TICK, SHORT_DELAY_TICK, LAST_ORDER_TICK);
        CommandTickRecorder recorder = new CommandTickRecorder();

        machine.setRecorder(recorder);
        RollbackGameScenario.run(List.of(machine), DELAY_CHANGE_TICKS, (round, index) -> true, () -> {
        });

        // The order of tick 49 runs 2 later; at 50 the delay of 5 skips 52 to 54; at 100 the delay of 1 waits for the first unsent tick 105.
        Assertions.assertEquals(List.of(LONG_DELAY_TICK - 1 + SHORT_DELAY, LONG_DELAY_TICK + LONG_DELAY, SHORT_DELAY_TICK + LONG_DELAY,
                                        LAST_ORDER_TICK + ROLLBACK_DELAY), recorder.commandTicks);
        Assertions.assertEquals(machine.getSession().getStampTick() - 1 + ROLLBACK_DELAY + 1, network.getTransport(peer).getHeldTurns(peer));
    }

    @Test
    void an_altered_game_is_reported_as_a_desync_by_every_participant() throws IOException {
        List<RollbackGameScenario.Machine> machines = this.createMachines(new int[]{DELAY, DELAY}, new InputMode[]{InputMode.DELAY, InputMode.DELAY});

        machines.get(1).setAlteration(ALTER_TICK);
        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> true, () -> {
        });

        Assertions.assertTrue(machines.get(0).getSession().getHashExchange().getDesyncMonitor().getMismatchCount() > 0);
        Assertions.assertTrue(machines.get(1).getSession().getHashExchange().getDesyncMonitor().getMismatchCount() > 0);
        Assertions.assertEquals(machines.get(0).getConfirmedHashes().subList(0, ALTER_TICK - 1),
                                machines.get(1).getConfirmedHashes().subList(0, ALTER_TICK - 1));
    }

    @Test
    void a_participant_that_leaves_a_rollback_game_is_reported_at_the_same_tick_by_every_other_one() throws IOException {
        List<RollbackGameScenario.Machine> machines = this.createMachines(new int[]{ROLLBACK_DELAY, DELAY, ROLLBACK_DELAY},
                                                                          new InputMode[]{InputMode.ROLLBACK, InputMode.ROLLBACK, InputMode.ROLLBACK});

        machines.get(1).setLeave(LEAVE_TICK, LEAVE_REASON);

        try (InfoLines lines = InfoLines.attach()) {
            RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> machine != 2 || round % SLOW_PERIOD == 0, () -> {
            });

            Assertions.assertTrue(lines.contains("ROLLBACK: Peer 1 LEFT (" + LEAVE_REASON + ") at tick " + (LEAVE_TICK + DELAY) + "."),
                                  "the departure is logged at INFO");
        }

        // The leaver's last input is the one of the tick before the leave plus its delay; the departure takes effect at the tick after it.
        Assertions.assertEquals(List.of((LEAVE_TICK + DELAY) + " Peer 1 LEFT (" + LEAVE_REASON + ")"), machines.get(0).getDepartures());
        Assertions.assertEquals(machines.get(0).getDepartures(), machines.get(2).getDepartures());
        Assertions.assertEquals(machines.get(0).getConfirmedHashes().subList(0, FRAME_COUNT),
                                machines.get(2).getConfirmedHashes().subList(0, FRAME_COUNT));
        Assertions.assertEquals(0, machines.get(0).getSession().getHashExchange().getDesyncMonitor().getMismatchCount());
    }

    @Test
    void a_wrapping_loop_reaches_the_confirmed_hashes_and_replay_of_the_direct_loop() throws IOException {
        int[] delays = {ROLLBACK_DELAY, ROLLBACK_DELAY};
        InputMode[] modes = {InputMode.ROLLBACK, InputMode.ROLLBACK};
        List<QueueingLoop> loops = List.of(new QueueingLoop(), new QueueingLoop());
        List<RollbackGameScenario.Machine> direct = this.createMachines(delays, modes);
        List<RollbackGameScenario.Machine> wrapped = this.createLoopMachines(delays, modes, loops);
        List<RollbackGameScenario.Machine> machines = new ArrayList<>(direct);
        List<ReplayRecorder> recorders = new ArrayList<>();

        machines.addAll(wrapped);

        for (RollbackGameScenario.Machine machine : machines) {
            recorders.add(this.scenario.record(machine, FRAME_COUNT));
        }

        RollbackGameScenario.run(direct, FRAME_COUNT, (round, machine) -> machine == 0 || round % SLOW_PERIOD == 0, () -> {
        });
        RollbackGameScenario.run(wrapped, FRAME_COUNT, (round, machine) -> machine == 0 || round % SLOW_PERIOD == 0, () -> {
        });

        List<Long> hashes = direct.getFirst().getConfirmedHashes().subList(0, FRAME_COUNT);

        for (int index = 0; index < machines.size(); index++) {
            RollbackSession session = machines.get(index).getSession();

            Assertions.assertEquals(hashes, machines.get(index).getConfirmedHashes().subList(0, FRAME_COUNT), "machine " + index);
            Assertions.assertEquals(0, session.getHashExchange().getDesyncMonitor().getMismatchCount(), "machine " + index);
        }

        for (int index = 0; index < loops.size(); index++) {
            QueueingLoop loop = loops.get(index);

            Assertions.assertEquals(loop.prepareCount, loop.submitCount, "every run of a tick prepares and hands over once");
            Assertions.assertTrue(loop.prepareCount >= wrapped.get(index).getSession().getTick(), "every tick runs through the loop");
        }

        RollbackSession predicting = wrapped.getFirst().getSession();

        Assertions.assertTrue(predicting.getStatistics().getRollbackCount() > 0);
        Assertions.assertTrue(loops.getFirst().prepareCount > predicting.getTick(), "the ticks that run again run through the loop");
        this.assertSameReplays(recorders);
    }

    @Test
    void a_game_that_cannot_snapshot_runs_in_delay_mode_whatever_the_policy_chooses() throws IOException {
        int[] delays = {ROLLBACK_DELAY, ROLLBACK_DELAY};
        int[] orderTicks = {FIRST_ORDER_TICK, SECOND_ORDER_TICK};
        List<LockstepPeer> peers = List.of(new LockstepPeer(0), new LockstepPeer(1));
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(peers);
        List<RollbackGameScenario.Machine> machines = new ArrayList<>();

        try (InfoLines lines = InfoLines.attach()) {
            for (int index = 0; index < peers.size(); index++) {
                LockstepPeer peer = peers.get(index);

                machines.add(this.scenario.createMachine(peer, network.getTransport(peer), this.createUnsnapshotSimulation(), SessionLoop.DIRECT,
                                                         RollbackGameScenario.RULES,
                                                         RollbackGameScenario.createFixedPolicy(delays[index], InputMode.ROLLBACK),
                                                         orderTicks[index]));
            }

            RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> machine == 0 || round % SLOW_PERIOD == 0, () -> {
            });

            Assertions.assertTrue(lines.contains("ROLLBACK: the game cannot snapshot, Peer 0 runs in DELAY mode only."), "the clamp is logged");
            Assertions.assertTrue(lines.contains("ROLLBACK: Peer 0 starts with DELAY " + ROLLBACK_DELAY + "."), "the start choice is logged");
        }

        List<Long> reference = this.runReference(delays);

        for (int index = 0; index < machines.size(); index++) {
            RollbackSession session = machines.get(index).getSession();

            Assertions.assertFalse(machines.get(index).getGame().canSnapshot(), "machine " + index);
            Assertions.assertEquals(new DelayChoice(ROLLBACK_DELAY, InputMode.DELAY), session.getChoice(), "machine " + index);
            Assertions.assertEquals(0, session.getStatistics().getRollbackCount(), "machine " + index);
            Assertions.assertEquals(reference, machines.get(index).getConfirmedHashes().subList(0, FRAME_COUNT), "machine " + index);
            Assertions.assertEquals(0, session.getHashExchange().getDesyncMonitor().getMismatchCount(), "machine " + index);
        }
    }

    @Test
    void rollback_session_should_refuse_rules_without_delay_mode_when_the_game_cannot_snapshot() throws IOException {
        SessionRules rules = SessionRules.tickStamped(RollbackGameScenario.MAXIMUM_DELAY, EnumSet.of(InputMode.ROLLBACK),
                                                      RollbackGameScenario.MAXIMUM_ROLLBACK_TICKS, RollbackGameScenario.HASH_INTERVAL);
        LockstepPeer peer = new LockstepPeer(0);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(peer));
        Simulation simulation = this.createUnsnapshotSimulation();
        DelayPolicy policy = RollbackGameScenario.createFixedPolicy(ROLLBACK_DELAY, InputMode.ROLLBACK);

        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> this.scenario.createMachine(peer, network.getTransport(peer), simulation, SessionLoop.DIRECT, rules, policy));
    }

    @Test
    void submit_inputs_should_refuse_a_hand_over_without_its_prepare_or_a_second_one() throws IOException {
        SessionLoop unprepared = sessionInputs -> new TickInputs() {
            @Override
            public void prepare(@NotNull Game game, int tick) {
            }

            @Override
            public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
                sessionInputs.submitInputs(game, tick, sink);
            }
        };
        SessionLoop twice = sessionInputs -> new TickInputs() {
            @Override
            public void prepare(@NotNull Game game, int tick) {
                sessionInputs.prepare(game, tick);
            }

            @Override
            public void submitInputs(@NotNull Game game, int tick, @NotNull CommandSink sink) {
                sessionInputs.submitInputs(game, tick, sink);
                sessionInputs.submitInputs(game, tick, sink);
            }
        };

        this.assertLoopRefused(unprepared);
        this.assertLoopRefused(twice);
    }

    @Test
    void the_effects_of_ticks_that_run_again_are_skipped_as_duplicates_or_cancelled() throws IOException {
        List<RollbackGameScenario.Machine> machines = this.createMachines(new int[]{ROLLBACK_DELAY, ROLLBACK_DELAY},
                                                                          new InputMode[]{InputMode.ROLLBACK, InputMode.ROLLBACK});
        RollbackSession session = machines.get(0).getSession();
        TickEffects effects = session.getSimulation().getEffects();

        session.getSimulation().addTickListener(new StateEffects(session));
        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> machine == 0 || round % SLOW_PERIOD == 0, effects::play);
        effects.play();

        Assertions.assertTrue(session.getStatistics().getRollbackCount() > 0);
        Assertions.assertTrue(effects.getSkippedCount() > 0);
        Assertions.assertTrue(effects.getCancelledCount() > 0);
        Assertions.assertEquals(effects.getPlayedCount() - effects.getCancelledCount(), EFFECTS_PER_TICK * session.getTick());
        Assertions.assertTrue(effects.getPendingCount() <= EFFECTS_PER_TICK * RollbackGameScenario.MAXIMUM_ROLLBACK_TICKS);
    }

    private @NotNull List<RollbackGameScenario.@NotNull Machine> createMachines(int @NotNull [] delays, @NotNull InputMode @NotNull [] modes) throws IOException {
        return this.createMachines(RollbackGameScenario.RULES, delays, modes);
    }

    private @NotNull List<RollbackGameScenario.@NotNull Machine> createMachines(@NotNull SessionRules rules, int @NotNull [] delays,
                                                                                @NotNull InputMode @NotNull [] modes) throws IOException {
        List<LockstepPeer> peers = new ArrayList<>();

        for (int index = 0; index < delays.length; index++) {
            peers.add(new LockstepPeer(index));
        }

        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(peers);
        int[] orderTicks = {FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK};
        List<RollbackGameScenario.Machine> machines = new ArrayList<>();

        for (int index = 0; index < peers.size(); index++) {
            LockstepPeer peer = peers.get(index);

            machines.add(this.scenario.createMachine(peer, network.getTransport(peer), rules,
                                                     RollbackGameScenario.createFixedPolicy(delays[index], modes[index]),
                                                     orderTicks[index % orderTicks.length]));
        }

        return machines;
    }

    /**
     * Creates machines whose sessions run on simulations created before them, each with its loop around the session's inputs.
     */
    private @NotNull List<RollbackGameScenario.@NotNull Machine> createLoopMachines(int @NotNull [] delays, @NotNull InputMode @NotNull [] modes,
                                                                                    @NotNull List<@NotNull QueueingLoop> loops) throws IOException {
        List<LockstepPeer> peers = new ArrayList<>();

        for (int index = 0; index < delays.length; index++) {
            peers.add(new LockstepPeer(index));
        }

        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(peers);
        LockstepGameScenario lockstep = this.scenario.getLockstep();
        int[] orderTicks = {FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK};
        List<RollbackGameScenario.Machine> machines = new ArrayList<>();

        for (int index = 0; index < peers.size(); index++) {
            LockstepPeer peer = peers.get(index);
            Simulation simulation = new Simulation(lockstep.createGame(lockstep.createSetup(LockstepGameScenario.SEED)));
            RollbackGameScenario.Machine machine = this.scenario.createMachine(peer, network.getTransport(peer), simulation, loops.get(index),
                                                                               RollbackGameScenario.RULES,
                                                                               RollbackGameScenario.createFixedPolicy(delays[index], modes[index]),
                                                                               orderTicks[index % orderTicks.length]);

            Assertions.assertSame(simulation, machine.getSession().getSimulation(), "the session runs on the given simulation");
            machines.add(machine);
        }

        return machines;
    }

    /**
     * Creates the simulation of a skirmish game that cannot snapshot.
     */
    private @NotNull Simulation createUnsnapshotSimulation() throws IOException {
        LockstepGameScenario lockstep = this.scenario.getLockstep();
        Game game = Game.create(lockstep.createDefinition().useSystem(UNSNAPSHOT, context -> new UnsnapshotSystem()).build(),
                                lockstep.createSetup(LockstepGameScenario.SEED));

        return new Simulation(game);
    }

    /**
     * Runs a machine alone whose session runs inside a loop and checks that its first tick fails on the hand-over of its inputs.
     */
    private void assertLoopRefused(@NotNull SessionLoop loop) throws IOException {
        LockstepPeer peer = new LockstepPeer(0);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(peer));
        LockstepGameScenario lockstep = this.scenario.getLockstep();
        Simulation simulation = new Simulation(lockstep.createGame(lockstep.createSetup(LockstepGameScenario.SEED)));
        RollbackGameScenario.Machine machine = this.scenario.createMachine(peer, network.getTransport(peer), simulation, loop,
                                                                           RollbackGameScenario.RULES,
                                                                           RollbackGameScenario.createFixedPolicy(ROLLBACK_DELAY, InputMode.DELAY));
        IllegalStateException refused = Assertions.assertThrows(IllegalStateException.class, () -> {
            for (int round = 0; round < GUARD_ROUNDS; round++) {
                machine.step();
            }
        });

        Assertions.assertTrue(refused.getMessage().contains("handed over without their prepare or twice"), refused.getMessage());
        Assertions.assertEquals(0, simulation.getTick(), "no tick ran");
    }

    /**
     * Creates machines whose first captures a snapshot every {@value #SNAPSHOT_INTERVAL} ticks and whose second every
     * {@value #LONG_SNAPSHOT_INTERVAL} ticks, more than the rollback depth; the others capture one before every tick.
     */
    private @NotNull List<RollbackGameScenario.@NotNull Machine> createSparseMachines(@NotNull SessionRules rules, int @NotNull [] delays,
                                                                                      @NotNull InputMode @NotNull [] modes) throws IOException {
        List<RollbackGameScenario.Machine> machines = this.createMachines(rules, delays, modes);

        machines.get(0).getSession().setSnapshotInterval(SNAPSHOT_INTERVAL);
        machines.get(1).getSession().setSnapshotInterval(LONG_SNAPSHOT_INTERVAL);

        return machines;
    }

    /**
     * Runs the reference of a game: the same machines in delay mode, stepped together, so that no machine predicts.
     */
    private @NotNull List<@NotNull Long> runReference(int @NotNull [] delays) throws IOException {
        InputMode[] modes = new InputMode[delays.length];

        Arrays.fill(modes, InputMode.DELAY);

        List<RollbackGameScenario.Machine> machines = this.createMachines(delays, modes);

        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> true, () -> {
        });

        for (RollbackGameScenario.Machine machine : machines) {
            Assertions.assertEquals(0, machine.getSession().getStatistics().getRollbackCount());
        }

        return machines.get(0).getConfirmedHashes().subList(0, FRAME_COUNT);
    }

    private void assertSameReplays(@NotNull List<@NotNull ReplayRecorder> recorders) {
        byte[] first = this.scenario.writeReplay(recorders.getFirst());

        for (ReplayRecorder recorder : recorders) {
            Assertions.assertArrayEquals(first, this.scenario.writeReplay(recorder));
        }
    }
}
