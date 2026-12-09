package org.fogofwarlabs.sc4j.engine.net.transport;

import org.fogofwarlabs.sc4j.engine.game.Game;
import org.fogofwarlabs.sc4j.engine.game.TickRate;
import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.fogofwarlabs.sc4j.engine.replay.ReplayRecorder;
import org.fogofwarlabs.sc4j.engine.rollback.*;
import org.fogofwarlabs.sc4j.engine.session.*;
import org.fogofwarlabs.sc4j.engine.simulation.Simulation;
import org.fogofwarlabs.sc4j.engine.simulation.TickListener;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Tests tick-stamped games of the engine test game over the datagram transport with redundant delivery on a simulated network whose links
 * each have their own one-way latency, with jitter and loss: two, four and ten machines in delay mode, rollback mode and mixed modes and
 * delays, and four machines in rollback mode with mixed snapshot intervals, confirm the state hashes and record the replay of a reference run
 * on a perfect network that waits for every input; a machine that leaves a rollback game is reported at the same tick by every other one; a
 * machine that falls silent is dropped by every other one at the same tick, and the others play on alike; machines with the engine's adaptive
 * delay policy choose by their rollback target, their opening target and their budget as the policy documents, from the round trip times they
 * measure under jitter, and play the same game.
 */
final class RollbackGameTest {
    private static final int FRAME_COUNT = 400;
    private static final int @NotNull [] ORDER_TICKS = {40, 150, 260, 90, 200, 310, 60, 170, 280, 120};

    private static final long ROUND_MILLIS = 10L;
    private static final long BASE_LATENCY_MILLIS = 10L;
    private static final long LATENCY_STEP_MILLIS = 20L;
    private static final int LATENCY_STEPS = 4;
    private static final long JITTER_MILLIS = 25L;
    private static final int LOSS_PERCENT = 10;
    private static final long LINK_SEED = 0x0F_2026_1201L;

    private static final long RESEND_MILLIS = 40L;
    private static final long OVERDUE_MILLIS = 300L;
    private static final long DROP_MILLIS = 1500L;
    private static final @NotNull TransportTimeouts TIMEOUTS = new TransportTimeouts(RESEND_MILLIS,
                                                                                     new WaitingTimes(OVERDUE_MILLIS, 0L, DROP_MILLIS));

    private static final int ROLLBACK_DELAY = 1;
    private static final int DELAY = 5;
    private static final int SHORT_DELAY = 2;

    private static final int SNAPSHOT_INTERVAL = 4;
    private static final int LONG_SNAPSHOT_INTERVAL = 11;

    private static final int MANY_PEERS = 10;
    private static final int THREE_PEERS = 3;

    private static final int LEAVE_TICK = 220;
    private static final @NotNull DepartureReason LEAVE_REASON = DepartureReason.of(7);
    private static final int SILENT_TICK = 180;

    /**
     * The rounds of {@value #ROUND_MILLIS} ms in which a machine of the adaptive policy runs one tick, so that its game runs about at the
     * network's time.
     */
    private static final int ROUNDS_PER_TICK = 5;
    private static final long FAR_LATENCY_MILLIS = 110L;
    private static final long NEAR_LATENCY_MILLIS = 40L;
    private static final long ADAPTIVE_JITTER_MILLIS = 40L;
    private static final int ADAPTIVE_LOSS_PERCENT = 5;
    private static final int ROLLBACK_TARGET = 1;
    private static final int OPENING_TARGET = 0;
    private static final long OPENING_MILLIS = 4000L;
    private static final int GENEROUS_BUDGET_PERCENT = 100_000;
    private static final int TIGHT_BUDGET_PERCENT = 1;
    private static final int HEAVY_SNAPSHOT_INTERVAL = 2;
    private static final long HEAVY_TICK_NANOS = TimeUnit.MILLISECONDS.toNanos(2L);

    /**
     * Chooses by the engine's adaptive delay policy and checks every choice against the rules the policy documents: at an evaluation tick with
     * a measured round trip time, rollback mode with the one-way ticks beyond the target (the opening target during the opening) as delay while
     * the game is within its budget, delay mode with the one-way ticks plus the margin once it is over budget; the current choice at every other
     * tick.
     */
    private static final class CheckedPolicy implements DelayPolicy {
        private final @NotNull AdaptiveDelayPolicy policy;

        private final @NotNull List<@NotNull String> mismatches;
        private final @NotNull List<@NotNull Long> roundTrips;

        private int openingChoices;
        private int laterChoices;

        private CheckedPolicy(@NotNull AdaptiveDelayPolicy policy) {
            this.policy = policy;

            this.mismatches = new ArrayList<>();
            this.roundTrips = new ArrayList<>();

            this.openingChoices = 0;
            this.laterChoices   = 0;
        }

        @Override
        public @NotNull DelayChoice chooseInitial(@NotNull SessionRules rules) {
            return this.policy.chooseInitial(rules);
        }

        @Override
        public @NotNull DelayChoice choose(@NotNull DelayContext context) {
            DelayChoice chosen = this.policy.choose(context);
            DelayChoice expected = this.expect(context);

            if (!expected.equals(chosen)) {
                this.mismatches.add("tick " + context.getTick() + ", " + context.getRoundTripMillis() + " ms: " + chosen + " instead of " + expected);
            }

            return chosen;
        }

        private @NotNull DelayChoice expect(@NotNull DelayContext context) {
            TickRate tickRate = context.getTickRate();
            SessionRules rules = context.getRules();
            int tick = context.getTick();
            long roundTripMillis = context.getRoundTripMillis();
            long evaluationTicks = Math.max(1L, tickRate.toTicks(TimeUnit.MILLISECONDS.toMicros(AdaptiveDelayPolicy.EVALUATION_MILLIS)));
            long openingTicks = tickRate.toTicks(TimeUnit.MILLISECONDS.toMicros(this.policy.getOpeningMillis()));
            boolean evaluated = tick % evaluationTicks == 0 || context.isTickRateChanged() ||
                                this.policy.getOpeningMillis() > 0 && tick == openingTicks;

            if (!evaluated || roundTripMillis == PeerTiming.UNKNOWN_ROUND_TRIP) {
                return context.getCurrent();
            }

            int oneWayTicks = (int) tickRate.toTicks(TimeUnit.MILLISECONDS.toMicros(roundTripMillis) / 2L);

            this.roundTrips.add(roundTripMillis);

            if (this.policy.isOverBudget()) {
                return new DelayChoice(Math.min(oneWayTicks + AdaptiveDelayPolicy.DELAY_MARGIN, rules.getMaximumDelay()), InputMode.DELAY);
            }

            boolean opening = tick < openingTicks;
            int target = Math.min(opening ? this.policy.getOpeningTarget() : this.policy.getRollbackTarget(), rules.getMaximumRollbackTicks());

            if (opening) {
                this.openingChoices++;
            } else {
                this.laterChoices++;
            }

            return new DelayChoice(Math.min(Math.max(AdaptiveDelayPolicy.ROLLBACK_DELAY, oneWayTicks - target), rules.getMaximumDelay()),
                                   InputMode.ROLLBACK);
        }
    }

    /**
     * Holds every tick for a while until the machine's policy went over its budget, so that its rollback work certainly exceeds a tight budget.
     */
    private static final class HeavyTicks implements TickListener {
        private final @NotNull AdaptiveDelayPolicy policy;

        private HeavyTicks(@NotNull AdaptiveDelayPolicy policy) {
            this.policy = policy;
        }

        @Override
        public void onTick(@NotNull Game game, int tick) {
            long end = System.nanoTime() + HEAVY_TICK_NANOS;

            while (!this.policy.isOverBudget() && System.nanoTime() < end) {
                Thread.onSpinWait();
            }
        }
    }


    private final @NotNull RollbackGameScenario scenario;
    private final @NotNull List<@NotNull SimulatedLockstepNetwork> networks;

    RollbackGameTest() {
        this.scenario = new RollbackGameScenario();
        this.networks = new ArrayList<>();
    }

    @AfterEach
    void closeNetworks() {
        for (SimulatedLockstepNetwork network : this.networks) {
            network.close();
        }
    }

    @Test
    void two_machines_in_delay_mode_reach_the_reference_run_over_lossy_links() throws IOException {
        this.assertReference(new int[]{DELAY, DELAY}, new InputMode[]{InputMode.DELAY, InputMode.DELAY});
    }

    @Test
    void two_machines_in_rollback_mode_roll_back_and_reach_the_reference_run_over_lossy_links() throws IOException {
        List<RollbackGameScenario.Machine> machines = this.assertReference(new int[]{ROLLBACK_DELAY, ROLLBACK_DELAY},
                                                                           new InputMode[]{InputMode.ROLLBACK, InputMode.ROLLBACK});

        Assertions.assertTrue(machines.get(0).getSession().getStatistics().getRollbackCount() +
                              machines.get(1).getSession().getStatistics().getRollbackCount() > 0);
    }

    @Test
    void four_machines_with_mixed_modes_and_delays_reach_the_reference_run_over_lossy_links() throws IOException {
        int[] delays = {ROLLBACK_DELAY, DELAY, 0, SHORT_DELAY};
        InputMode[] modes = {InputMode.ROLLBACK, InputMode.DELAY, InputMode.ROLLBACK, InputMode.DELAY};
        List<RollbackGameScenario.Machine> machines = this.assertReference(delays, modes);

        Assertions.assertTrue(machines.get(0).getSession().getStatistics().getRollbackCount() +
                              machines.get(2).getSession().getStatistics().getRollbackCount() > 0);
        Assertions.assertEquals(0, machines.get(1).getSession().getStatistics().getRollbackCount());
    }

    @Test
    void four_machines_with_sparse_snapshots_reach_the_reference_run_over_lossy_links() throws IOException {
        int[] delays = {ROLLBACK_DELAY, ROLLBACK_DELAY, ROLLBACK_DELAY, ROLLBACK_DELAY};
        InputMode[] modes = {InputMode.ROLLBACK, InputMode.ROLLBACK, InputMode.ROLLBACK, InputMode.ROLLBACK};
        int[] snapshotIntervals = {SNAPSHOT_INTERVAL, LONG_SNAPSHOT_INTERVAL, Timeline.DEFAULT_SNAPSHOT_INTERVAL, SNAPSHOT_INTERVAL};
        List<RollbackGameScenario.Machine> machines = this.assertReference(delays, modes, snapshotIntervals);
        int rollbacks = 0;

        for (int index = 0; index < machines.size(); index++) {
            RollbackSession session = machines.get(index).getSession();

            Assertions.assertEquals(snapshotIntervals[index], session.getSnapshotInterval());

            if (snapshotIntervals[index] != Timeline.DEFAULT_SNAPSHOT_INTERVAL) {
                rollbacks += session.getStatistics().getRollbackCount();
            }
        }

        Assertions.assertTrue(rollbacks > 0, "the machines with sparse snapshots roll back");
    }

    @Test
    void ten_machines_in_rollback_mode_reach_the_reference_run_over_lossy_links() throws IOException {
        int[] delays = new int[MANY_PEERS];
        InputMode[] modes = new InputMode[MANY_PEERS];

        Arrays.fill(delays, ROLLBACK_DELAY);
        Arrays.fill(modes, InputMode.ROLLBACK);

        List<RollbackGameScenario.Machine> machines = this.assertReference(delays, modes);
        int rollbacks = 0;

        for (RollbackGameScenario.Machine machine : machines) {
            rollbacks += machine.getSession().getStatistics().getRollbackCount();
        }

        Assertions.assertTrue(rollbacks > 0);
    }

    @Test
    void a_machine_that_leaves_a_rollback_game_is_reported_at_the_same_tick_by_every_other_one() throws IOException {
        SimulatedLockstepNetwork network = this.createNetwork(THREE_PEERS);
        int[] delays = {ROLLBACK_DELAY, DELAY, ROLLBACK_DELAY};
        InputMode[] modes = {InputMode.ROLLBACK, InputMode.ROLLBACK, InputMode.ROLLBACK};
        List<RollbackGameScenario.Machine> machines = this.createMachines(network, delays, modes);

        machines.get(1).setLeave(LEAVE_TICK, LEAVE_REASON);
        this.run(machines, network);

        // The leaver's last input is the one of the tick before the leave plus its delay; the departure takes effect at the tick after it.
        Assertions.assertEquals(List.of((LEAVE_TICK + DELAY) + " Peer 1 LEFT (" + LEAVE_REASON + ")"), machines.get(0).getDepartures());
        Assertions.assertEquals(machines.get(0).getDepartures(), machines.get(2).getDepartures());
        Assertions.assertEquals(machines.get(0).getConfirmedHashes().subList(0, FRAME_COUNT),
                                machines.get(2).getConfirmedHashes().subList(0, FRAME_COUNT));
        Assertions.assertEquals(0, machines.get(0).getSession().getHashExchange().getDesyncMonitor().getMismatchCount());
        Assertions.assertTrue(network.getLostCount() > 0, "the links lose datagrams");
    }

    @Test
    void a_silent_machine_is_dropped_at_the_same_tick_by_every_other_one_which_play_on_alike() throws IOException {
        SimulatedLockstepNetwork network = this.createNetwork(THREE_PEERS);
        int[] delays = {ROLLBACK_DELAY, SHORT_DELAY, ROLLBACK_DELAY};
        InputMode[] modes = {InputMode.ROLLBACK, InputMode.DELAY, InputMode.ROLLBACK};
        List<RollbackGameScenario.Machine> machines = this.createMachines(network, delays, modes);

        machines.get(1).setSilence(SILENT_TICK);
        this.run(machines, network);

        List<String> departures = machines.get(0).getDepartures();

        Assertions.assertEquals(1, departures.size());
        Assertions.assertTrue(departures.getFirst().endsWith(" Peer 1 DROPPED (0)"), departures.getFirst());
        Assertions.assertEquals(departures, machines.get(2).getDepartures());
        Assertions.assertEquals(machines.get(0).getConfirmedHashes().subList(0, FRAME_COUNT),
                                machines.get(2).getConfirmedHashes().subList(0, FRAME_COUNT));
        Assertions.assertEquals(0, machines.get(2).getSession().getHashExchange().getDesyncMonitor().getMismatchCount());
    }

    @Test
    void adaptive_policies_choose_by_their_targets_and_budget_under_jitter_and_play_the_same_game() throws IOException {
        SimulatedLockstepNetwork network = this.createNetwork(THREE_PEERS);
        List<LockstepPeer> peers = network.getPeers();
        List<CheckedPolicy> policies = new ArrayList<>(THREE_PEERS);
        List<RollbackGameScenario.Machine> machines = new ArrayList<>(THREE_PEERS);
        List<ReplayRecorder> recorders = new ArrayList<>(THREE_PEERS);

        // The first machine is far from the others, which are near each other.
        for (LockstepPeer source : peers) {
            for (LockstepPeer target : peers) {
                if (source != target) {
                    long latencyMillis = source == peers.getFirst() || target == peers.getFirst() ? FAR_LATENCY_MILLIS : NEAR_LATENCY_MILLIS;

                    network.setConditions(source, target, new LinkConditions(latencyMillis, ADAPTIVE_JITTER_MILLIS, ADAPTIVE_LOSS_PERCENT));
                }
            }
        }

        for (int index = 0; index < THREE_PEERS; index++) {
            AdaptiveDelayPolicy policy = new AdaptiveDelayPolicy();
            LockstepPeer peer = peers.get(index);
            Game game = this.scenario.getLockstep().createGame(this.scenario.getLockstep().createSetup(LockstepGameScenario.SEED));
            Simulation simulation = new Simulation(game);

            policy.setBudgetPercent(GENEROUS_BUDGET_PERCENT);

            if (index == 0) {
                policy.setRollbackTarget(ROLLBACK_TARGET);
                policy.setOpening(OPENING_TARGET, OPENING_MILLIS);
            } else if (index == THREE_PEERS - 1) {
                policy.setBudgetPercent(TIGHT_BUDGET_PERCENT);
                simulation.addTickListener(new HeavyTicks(policy));
            }

            policies.add(new CheckedPolicy(policy));
            machines.add(this.scenario.createMachine(peer, network.getTransport(peer), simulation, SessionInputsWrapper.NONE,
                                                     RollbackGameScenario.RULES, policies.getLast(), ORDER_TICKS[index]));
            recorders.add(this.scenario.record(machines.getLast(), FRAME_COUNT));
        }

        machines.getLast().getSession().setSnapshotInterval(HEAVY_SNAPSHOT_INTERVAL);
        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> round % ROUNDS_PER_TICK == 0, () -> network.advance(ROUND_MILLIS));

        byte[] replay = this.scenario.writeReplay(recorders.getFirst());

        for (int index = 0; index < THREE_PEERS; index++) {
            CheckedPolicy policy = policies.get(index);

            Assertions.assertEquals(List.of(), policy.mismatches, "machine " + index);
            Assertions.assertTrue(policy.roundTrips.stream().distinct().count() > 1, "machine " + index + " measures jittering round trips");
            Assertions.assertEquals(machines.getFirst().getConfirmedHashes().subList(0, FRAME_COUNT),
                                    machines.get(index).getConfirmedHashes().subList(0, FRAME_COUNT), "machine " + index);
            Assertions.assertArrayEquals(replay, this.scenario.writeReplay(recorders.get(index)), "machine " + index);
            Assertions.assertEquals(0, machines.get(index).getSession().getHashExchange().getDesyncMonitor().getMismatchCount(), "machine " + index);
        }

        Assertions.assertTrue(policies.getFirst().openingChoices > 0 && policies.getFirst().laterChoices > 0, "choices in and after the opening");
        Assertions.assertFalse(policies.get(1).policy.isOverBudget(), "a generous budget holds");
        Assertions.assertTrue(policies.getLast().policy.isOverBudget(), "heavy ticks exceed a tight budget");
        Assertions.assertEquals(InputMode.ROLLBACK, machines.get(1).getSession().getChoice().getMode());
        Assertions.assertEquals(InputMode.DELAY, machines.getLast().getSession().getChoice().getMode());
    }

    /**
     * Runs a game of the given delays and modes over the lossy links, with a snapshot before every tick, and asserts that every machine confirms
     * the state hashes and records the replay of the reference run.
     */
    private @NotNull List<RollbackGameScenario.@NotNull Machine> assertReference(int @NotNull [] delays, @NotNull InputMode @NotNull [] modes) throws IOException {
        int[] snapshotIntervals = new int[delays.length];

        Arrays.fill(snapshotIntervals, Timeline.DEFAULT_SNAPSHOT_INTERVAL);

        return this.assertReference(delays, modes, snapshotIntervals);
    }

    /**
     * Runs a game of the given delays, modes and snapshot intervals over the lossy links and asserts that every machine confirms the state hashes
     * and records the replay of the reference run.
     */
    private @NotNull List<RollbackGameScenario.@NotNull Machine> assertReference(int @NotNull [] delays, @NotNull InputMode @NotNull [] modes,
                                                                                 int @NotNull [] snapshotIntervals) throws IOException {
        SimulatedLockstepNetwork network = this.createNetwork(delays.length);
        List<RollbackGameScenario.Machine> machines = this.createMachines(network, delays, modes);
        List<ReplayRecorder> recorders = new ArrayList<>();

        for (int index = 0; index < machines.size(); index++) {
            RollbackGameScenario.Machine machine = machines.get(index);

            machine.getSession().setSnapshotInterval(snapshotIntervals[index]);
            recorders.add(this.scenario.record(machine, FRAME_COUNT));
        }

        this.run(machines, network);

        LockstepPeer first = network.getPeers().get(0);
        LockstepPeer second = network.getPeers().get(1);
        PeerTiming timing = network.getTransport(first).getPeerTiming();

        Assertions.assertNotNull(timing);
        Assertions.assertTrue(timing.getRoundTripMillis(second) >= network.getConditions(first, second).getLatencyMillis() +
                                                                   network.getConditions(second, first).getLatencyMillis());
        Assertions.assertTrue(network.getLostCount() > 0, "the links lose datagrams");

        InMemoryLockstepNetwork perfect = new InMemoryLockstepNetwork(network.getPeers());
        List<RollbackGameScenario.Machine> reference = new ArrayList<>();

        for (int index = 0; index < delays.length; index++) {
            LockstepPeer peer = perfect.getPeers().get(index);

            reference.add(this.scenario.createMachine(peer, perfect.getTransport(peer), RollbackGameScenario.RULES,
                                                      RollbackGameScenario.createFixedPolicy(delays[index], InputMode.DELAY), ORDER_TICKS[index]));
        }

        ReplayRecorder referenceRecorder = this.scenario.record(reference.getFirst(), FRAME_COUNT);

        RollbackGameScenario.run(reference, FRAME_COUNT, (round, machine) -> true, () -> {
        });

        List<Long> referenceHashes = reference.getFirst().getConfirmedHashes().subList(0, FRAME_COUNT);
        byte[] referenceReplay = this.scenario.writeReplay(referenceRecorder);

        for (int index = 0; index < machines.size(); index++) {
            RollbackSession session = machines.get(index).getSession();

            Assertions.assertEquals(referenceHashes, machines.get(index).getConfirmedHashes().subList(0, FRAME_COUNT), "machine " + index);
            Assertions.assertArrayEquals(referenceReplay, this.scenario.writeReplay(recorders.get(index)), "machine " + index);
            Assertions.assertEquals(0, session.getHashExchange().getDesyncMonitor().getMismatchCount(), "machine " + index);
        }

        return machines;
    }

    /**
     * Runs the machines one step per round; a machine that falls silent is disconnected from the network.
     */
    private void run(@NotNull List<RollbackGameScenario.@NotNull Machine> machines, @NotNull SimulatedLockstepNetwork network) {
        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> true, () -> {
            for (int index = 0; index < machines.size(); index++) {
                if (machines.get(index).isSilent()) {
                    network.disconnect(network.getPeers().get(index));
                }
            }

            network.advance(ROUND_MILLIS);
        });
    }

    /**
     * Creates a simulated network of tick-stamped transports whose links have mixed one-way latencies, jitter and loss: the latency of each
     * direction depends on both machines, so that the two directions between two machines may differ.
     */
    private @NotNull SimulatedLockstepNetwork createNetwork(int count) {
        List<LockstepPeer> peers = new ArrayList<>(count);

        for (int index = 0; index < count; index++) {
            peers.add(new LockstepPeer(index));
        }

        SimulatedLockstepNetwork network = new SimulatedLockstepNetwork(peers, SessionKind.TICK_STAMPED, TIMEOUTS, LINK_SEED);

        this.networks.add(network);

        for (int source = 0; source < count; source++) {
            for (int target = 0; target < count; target++) {
                if (source != target) {
                    long latencyMillis = BASE_LATENCY_MILLIS + LATENCY_STEP_MILLIS * ((source + 2 * target) % LATENCY_STEPS);

                    network.setConditions(peers.get(source), peers.get(target), new LinkConditions(latencyMillis, JITTER_MILLIS, LOSS_PERCENT));
                }
            }
        }

        return network;
    }

    private @NotNull List<RollbackGameScenario.@NotNull Machine> createMachines(@NotNull SimulatedLockstepNetwork network,
                                                                                int @NotNull [] delays, @NotNull InputMode @NotNull [] modes) throws IOException {
        List<RollbackGameScenario.Machine> machines = new ArrayList<>(delays.length);

        for (int index = 0; index < delays.length; index++) {
            LockstepPeer peer = network.getPeers().get(index);

            machines.add(this.scenario.createMachine(peer, network.getTransport(peer), RollbackGameScenario.RULES,
                                                     RollbackGameScenario.createFixedPolicy(delays[index], modes[index]), ORDER_TICKS[index]));
        }

        return machines;
    }
}
