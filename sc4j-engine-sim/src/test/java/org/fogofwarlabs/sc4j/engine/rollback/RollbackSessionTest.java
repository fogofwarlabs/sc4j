package org.fogofwarlabs.sc4j.engine.rollback;

import org.fogofwarlabs.sc4j.engine.command.CommandType;
import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.lockstep.InMemoryLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.player.Player;
import org.fogofwarlabs.sc4j.engine.replay.ReplayRecorder;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.fogofwarlabs.sc4j.engine.simulation.TickEffects;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.engine.simulation.TickRecorder;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * Tests the rollback session over the in-memory transport: machines that predict while the others run behind roll back and reach the same
 * confirmed state hashes and replay as a reference run that waits for every input, also with mixed modes and delays; a delay change never
 * stamps an input before one already sent and fills the ticks it skips with empty inputs; an altered game is reported as a desync by every
 * participant; a participant that leaves is reported at the same tick by every other one; the effects of ticks that run again are skipped as
 * duplicates or cancelled.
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
        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> machine != 2 || round % SLOW_PERIOD == 0, () -> {
        });

        // The leaver's last input is the one of the tick before the leave plus its delay; the departure takes effect at the tick after it.
        Assertions.assertEquals(List.of((LEAVE_TICK + DELAY) + " Peer 1 LEFT (" + LEAVE_REASON + ")"), machines.get(0).getDepartures());
        Assertions.assertEquals(machines.get(0).getDepartures(), machines.get(2).getDepartures());
        Assertions.assertEquals(machines.get(0).getConfirmedHashes().subList(0, FRAME_COUNT),
                                machines.get(2).getConfirmedHashes().subList(0, FRAME_COUNT));
        Assertions.assertEquals(0, machines.get(0).getSession().getHashExchange().getDesyncMonitor().getMismatchCount());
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
        List<LockstepPeer> peers = new ArrayList<>();

        for (int index = 0; index < delays.length; index++) {
            peers.add(new LockstepPeer(index));
        }

        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(peers);
        int[] orderTicks = {FIRST_ORDER_TICK, SECOND_ORDER_TICK, THIRD_ORDER_TICK};
        List<RollbackGameScenario.Machine> machines = new ArrayList<>();

        for (int index = 0; index < peers.size(); index++) {
            LockstepPeer peer = peers.get(index);

            machines.add(this.scenario.createMachine(peer, network.getTransport(peer), RollbackGameScenario.RULES,
                                                     RollbackGameScenario.createFixedPolicy(delays[index], modes[index]),
                                                     orderTicks[index % orderTicks.length]));
        }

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
