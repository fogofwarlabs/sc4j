package org.fogofwarlabs.sc4j.engine.net.transport;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.lockstep.DepartureReason;
import org.fogofwarlabs.sc4j.engine.lockstep.InMemoryLockstepNetwork;
import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.lockstep.WaitingTimes;
import org.fogofwarlabs.sc4j.engine.replay.ReplayRecorder;
import org.fogofwarlabs.sc4j.engine.rollback.RollbackGameScenario;
import org.fogofwarlabs.sc4j.engine.rollback.RollbackSession;
import org.fogofwarlabs.sc4j.engine.session.InputMode;
import org.fogofwarlabs.sc4j.engine.session.PeerTiming;
import org.fogofwarlabs.sc4j.engine.timeline.Timeline;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.DelayedDatagramLink;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.PeerReachability;
import org.fogofwarlabs.sc4j.net.test.ManualNetworkClock;
import org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Tests tick-stamped games over the datagram transport with redundant delivery on an in-memory network with injected latency, jitter and
 * loss: two, four and ten machines in delay mode, rollback mode and mixed modes and delays, and four machines in rollback mode with mixed
 * snapshot intervals, which rewind from older snapshots, confirm the state hashes and record the replay of a reference run without latency that
 * waits for every input; a machine that leaves a rollback game is reported at the same tick by every other one; a machine that falls silent is
 * dropped by every other one at the same tick, and the others play on alike.
 */
final class RollbackGameTest {
    private static final int SESSION_ID = 0x2026_1201;
    private static final int FRAME_COUNT = 400;
    private static final int @NotNull [] ORDER_TICKS = {40, 150, 260, 90, 200, 310, 60, 170, 280, 120};

    private static final long ROUND_MILLIS = 10L;
    private static final long LATENCY_MILLIS = 30L;
    private static final long JITTER_MILLIS = 25L;
    private static final int LOSS_PERCENT = 10;
    private static final long LINK_SEED = 0x0F_2026_1201L;

    private static final long RESEND_MILLIS = 40L;
    private static final long OVERDUE_MILLIS = 300L;
    private static final long DROP_MILLIS = 1500L;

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

    private final @NotNull RollbackGameScenario scenario;

    private final @NotNull ManualNetworkClock clock;
    private final @NotNull List<@NotNull DatagramLink<InetSocketAddress>> endpoints;

    RollbackGameTest() {
        this.scenario = new RollbackGameScenario();

        this.clock     = new ManualNetworkClock();
        this.endpoints = new ArrayList<>();
    }

    @AfterEach
    void closeEndpoints() {
        for (DatagramLink<InetSocketAddress> endpoint : this.endpoints) {
            IgnoreException.execute(
                    endpoint::close
            );
        }
    }

    @Test
    void two_machines_in_delay_mode_reach_the_reference_run_over_a_lossy_link() throws IOException {
        this.assertReference(new int[]{DELAY, DELAY}, new InputMode[]{InputMode.DELAY, InputMode.DELAY});
    }

    @Test
    void two_machines_in_rollback_mode_roll_back_and_reach_the_reference_run_over_a_lossy_link() throws IOException {
        List<RollbackGameScenario.Machine> machines = this.assertReference(new int[]{ROLLBACK_DELAY, ROLLBACK_DELAY},
                                                                           new InputMode[]{InputMode.ROLLBACK, InputMode.ROLLBACK});

        Assertions.assertTrue(machines.get(0).getSession().getStatistics().getRollbackCount() +
                              machines.get(1).getSession().getStatistics().getRollbackCount() > 0);
    }

    @Test
    void four_machines_with_mixed_modes_and_delays_reach_the_reference_run_over_a_lossy_link() throws IOException {
        int[] delays = {ROLLBACK_DELAY, DELAY, 0, SHORT_DELAY};
        InputMode[] modes = {InputMode.ROLLBACK, InputMode.DELAY, InputMode.ROLLBACK, InputMode.DELAY};
        List<RollbackGameScenario.Machine> machines = this.assertReference(delays, modes);

        Assertions.assertTrue(machines.get(0).getSession().getStatistics().getRollbackCount() +
                              machines.get(2).getSession().getStatistics().getRollbackCount() > 0);
        Assertions.assertEquals(0, machines.get(1).getSession().getStatistics().getRollbackCount());
    }

    @Test
    void four_machines_with_sparse_snapshots_reach_the_reference_run_over_a_lossy_link() throws IOException {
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
    void ten_machines_in_rollback_mode_reach_the_reference_run_over_a_lossy_link() throws IOException {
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
        List<DatagramLockstepTransport<InetSocketAddress>> transports = this.createTransports(THREE_PEERS);
        int[] delays = {ROLLBACK_DELAY, DELAY, ROLLBACK_DELAY};
        InputMode[] modes = {InputMode.ROLLBACK, InputMode.ROLLBACK, InputMode.ROLLBACK};
        List<RollbackGameScenario.Machine> machines = this.createMachines(transports, delays, modes);

        machines.get(1).setLeave(LEAVE_TICK, LEAVE_REASON);
        this.run(machines, transports);

        // The leaver's last input is the one of the tick before the leave plus its delay; the departure takes effect at the tick after it.
        Assertions.assertEquals(List.of((LEAVE_TICK + DELAY) + " Peer 1 LEFT (" + LEAVE_REASON + ")"), machines.get(0).getDepartures());
        Assertions.assertEquals(machines.get(0).getDepartures(), machines.get(2).getDepartures());
        Assertions.assertEquals(machines.get(0).getConfirmedHashes().subList(0, FRAME_COUNT),
                                machines.get(2).getConfirmedHashes().subList(0, FRAME_COUNT));
        Assertions.assertEquals(0, machines.get(0).getSession().getHashExchange().getDesyncMonitor().getMismatchCount());
    }

    @Test
    void a_silent_machine_is_dropped_at_the_same_tick_by_every_other_one_which_play_on_alike() throws IOException {
        List<DatagramLockstepTransport<InetSocketAddress>> transports = this.createTransports(THREE_PEERS);
        int[] delays = {ROLLBACK_DELAY, SHORT_DELAY, ROLLBACK_DELAY};
        InputMode[] modes = {InputMode.ROLLBACK, InputMode.DELAY, InputMode.ROLLBACK};
        List<RollbackGameScenario.Machine> machines = this.createMachines(transports, delays, modes);

        machines.get(1).setSilence(SILENT_TICK);
        this.run(machines, transports);

        List<String> departures = machines.get(0).getDepartures();

        Assertions.assertEquals(1, departures.size());
        Assertions.assertTrue(departures.getFirst().endsWith(" Peer 1 DROPPED (0)"), departures.getFirst());
        Assertions.assertEquals(departures, machines.get(2).getDepartures());
        Assertions.assertEquals(machines.get(0).getConfirmedHashes().subList(0, FRAME_COUNT),
                                machines.get(2).getConfirmedHashes().subList(0, FRAME_COUNT));
        Assertions.assertEquals(0, machines.get(2).getSession().getHashExchange().getDesyncMonitor().getMismatchCount());
    }

    /**
     * Runs a game of the given delays and modes over the lossy link, with a snapshot before every tick, and asserts that every machine confirms
     * the state hashes and records the replay of the reference run.
     */
    private @NotNull List<RollbackGameScenario.@NotNull Machine> assertReference(int @NotNull [] delays, @NotNull InputMode @NotNull [] modes) throws IOException {
        int[] snapshotIntervals = new int[delays.length];

        Arrays.fill(snapshotIntervals, Timeline.DEFAULT_SNAPSHOT_INTERVAL);

        return this.assertReference(delays, modes, snapshotIntervals);
    }

    /**
     * Runs a game of the given delays, modes and snapshot intervals over the lossy link and asserts that every machine confirms the state hashes
     * and records the replay of the reference run.
     */
    private @NotNull List<RollbackGameScenario.@NotNull Machine> assertReference(int @NotNull [] delays, @NotNull InputMode @NotNull [] modes,
                                                                                 int @NotNull [] snapshotIntervals) throws IOException {
        List<DatagramLockstepTransport<InetSocketAddress>> transports = this.createTransports(delays.length);
        List<RollbackGameScenario.Machine> machines = this.createMachines(transports, delays, modes);
        List<ReplayRecorder> recorders = new ArrayList<>();

        for (int index = 0; index < machines.size(); index++) {
            RollbackGameScenario.Machine machine = machines.get(index);

            machine.getSession().setSnapshotInterval(snapshotIntervals[index]);
            recorders.add(this.scenario.record(machine, FRAME_COUNT));
        }

        this.run(machines, transports);

        PeerTiming timing = transports.get(0).getPeerTiming();

        Assertions.assertNotNull(timing);
        Assertions.assertTrue(timing.getRoundTripMillis(transports.get(1).getLocalPeer()) >= 2 * LATENCY_MILLIS);

        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(this.createPeers(delays.length));
        List<RollbackGameScenario.Machine> reference = new ArrayList<>();

        for (int index = 0; index < delays.length; index++) {
            LockstepPeer peer = network.getPeers().get(index);

            reference.add(this.scenario.createMachine(peer, network.getTransport(peer), RollbackGameScenario.RULES,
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

    private void run(@NotNull List<RollbackGameScenario.@NotNull Machine> machines,
                     @NotNull List<@NotNull DatagramLockstepTransport<InetSocketAddress>> transports) {
        RollbackGameScenario.run(machines, FRAME_COUNT, (round, machine) -> true, () -> {
            this.clock.advance(ROUND_MILLIS);

            for (int index = 0; index < transports.size(); index++) {
                if (!machines.get(index).isSilent()) {
                    transports.get(index).poll();
                }
            }
        });
    }

    private @NotNull List<@NotNull LockstepPeer> createPeers(int count) {
        List<LockstepPeer> peers = new ArrayList<>(count);

        for (int index = 0; index < count; index++) {
            peers.add(new LockstepPeer(index));
        }

        return peers;
    }

    private @NotNull List<@NotNull DatagramLockstepTransport<InetSocketAddress>> createTransports(int count) throws IOException {
        InMemoryDatagramNetwork network = new InMemoryDatagramNetwork();
        List<LockstepPeer> peers = this.createPeers(count);
        List<PeerRoute<InetSocketAddress>> addresses = new ArrayList<>(count);
        List<DatagramLink<InetSocketAddress>> opened = new ArrayList<>(count);
        TransportTimeouts timeouts = new TransportTimeouts(RESEND_MILLIS, new WaitingTimes(OVERDUE_MILLIS, 0L, DROP_MILLIS));
        List<DatagramLockstepTransport<InetSocketAddress>> transports = new ArrayList<>(count);

        for (int index = 0; index < count; index++) {
            DatagramEndpoint endpoint = network.open();
            DatagramLink<InetSocketAddress> link = new DelayedDatagramLink<>(endpoint, this.clock, LINK_SEED + index,
                                                                             LATENCY_MILLIS, JITTER_MILLIS, LOSS_PERCENT);

            opened.add(link);
            this.endpoints.add(link);
            addresses.add(new PeerRoute<>(peers.get(index), endpoint.getLocalAddress()));
        }

        for (int index = 0; index < count; index++) {
            transports.add(new DatagramLockstepTransport<>(opened.get(index), PeerReachability.direct(),
                                                           this.clock, timeouts, new RedundantDelivery(),
                                                           SESSION_ID, addresses, peers.get(index)));
        }

        return transports;
    }

    private @NotNull List<RollbackGameScenario.@NotNull Machine> createMachines(@NotNull List<@NotNull DatagramLockstepTransport<InetSocketAddress>> transports,
                                                                                int @NotNull [] delays, @NotNull InputMode @NotNull [] modes) throws IOException {
        List<RollbackGameScenario.Machine> machines = new ArrayList<>(transports.size());

        for (int index = 0; index < transports.size(); index++) {
            DatagramLockstepTransport<InetSocketAddress> transport = transports.get(index);

            machines.add(this.scenario.createMachine(transport.getLocalPeer(), transport, RollbackGameScenario.RULES,
                                                     RollbackGameScenario.createFixedPolicy(delays[index], modes[index]), ORDER_TICKS[index]));
        }

        return machines;
    }
}
