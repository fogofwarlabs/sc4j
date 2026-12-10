package org.fogofwarlabs.sc4j.engine.net.game;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.engine.net.transport.PeerRoute;
import org.fogofwarlabs.sc4j.net.DelayedDatagramLink;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.fogofwarlabs.sc4j.net.test.ManualNetworkClock;
import org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the start barrier of three participants over an in-memory network with loss: a stage passes on every machine once every participant
 * reported it, and tells whom it awaits and for how long; a participant that leaves or that a machine removes no longer holds a stage; the
 * barrier never drops a participant itself.
 */
final class StartBarrierTest {
    private static final long LINK_SEED = 0xba77L;
    private static final long LATENCY_MILLIS = 5L;
    private static final long JITTER_MILLIS = 30L;
    private static final int LOSS_PERCENT = 20;

    private static final long ROUND_MILLIS = 5L;
    private static final int ROUND_LIMIT = 20_000;

    private static final int PARTICIPANT_COUNT = 3;
    private static final long SILENT_MILLIS = 60_000L;

    private static final @NotNull String READY_STAGE = "ready";
    private static final @NotNull String LOADED_STAGE = "loaded";

    /**
     * Tests a condition of the polled barriers.
     */
    @FunctionalInterface
    private interface Condition {
        boolean isMet();
    }


    private final @NotNull InMemoryDatagramNetwork network;
    private final @NotNull ManualNetworkClock clock;

    private final @NotNull List<@NotNull PeerMessages<InetSocketAddress>> messages;
    private final @NotNull List<@NotNull StartBarrier> barriers;

    StartBarrierTest() {
        this.network = new InMemoryDatagramNetwork();
        this.clock   = new ManualNetworkClock();

        this.messages = new ArrayList<>();
        this.barriers = new ArrayList<>();
    }

    @AfterEach
    void closeMachines() throws IOException {
        for (PeerMessages<InetSocketAddress> machine : this.messages) {
            machine.close();
        }
    }

    @Test
    void a_stage_passes_once_every_participant_reported_it() throws IOException {
        this.openMachines();

        StartBarrier first = this.barriers.get(0);
        StartBarrier second = this.barriers.get(1);
        StartBarrier third = this.barriers.get(2);
        LockstepPeer firstPeer = this.messages.get(0).getLocalPeer();
        LockstepPeer secondPeer = this.messages.get(1).getLocalPeer();
        LockstepPeer thirdPeer = this.messages.get(2).getLocalPeer();

        Assertions.assertEquals(-1L, first.getWaitingMillis(READY_STAGE));
        Assertions.assertEquals(List.of(firstPeer, secondPeer, thirdPeer), first.getAwaitedPeers(READY_STAGE));

        first.report(READY_STAGE);
        second.report(READY_STAGE);
        this.pollUntil(() -> first.getAwaitedPeers(READY_STAGE).equals(List.of(thirdPeer)) &&
                             third.getAwaitedPeers(READY_STAGE).equals(List.of(thirdPeer)));

        Assertions.assertTrue(first.isReported(READY_STAGE));
        Assertions.assertFalse(third.isReported(READY_STAGE));
        Assertions.assertFalse(first.isPassed(READY_STAGE) || second.isPassed(READY_STAGE) || third.isPassed(READY_STAGE));
        Assertions.assertTrue(first.getWaitingMillis(READY_STAGE) > 0L, "the waiting time runs from the report");

        third.report(READY_STAGE);
        third.report(READY_STAGE);
        this.pollUntil(() -> first.isPassed(READY_STAGE) && second.isPassed(READY_STAGE) && third.isPassed(READY_STAGE));

        Assertions.assertTrue(first.getAwaitedPeers(READY_STAGE).isEmpty());
        Assertions.assertFalse(first.isPassed(LOADED_STAGE), "every stage is passed on its own");
    }

    @Test
    void a_participant_that_leaves_or_is_removed_no_longer_holds_a_stage() throws IOException {
        this.openMachines();

        StartBarrier first = this.barriers.get(0);
        StartBarrier second = this.barriers.get(1);
        PeerMessages<InetSocketAddress> thirdMessages = this.messages.get(2);

        first.report(READY_STAGE);
        second.report(READY_STAGE);
        thirdMessages.leave();
        this.pollUntil(() -> first.isPassed(READY_STAGE) && second.isPassed(READY_STAGE));

        Assertions.assertThrows(IllegalStateException.class, () -> this.barriers.get(2).report(READY_STAGE));

        first.report(LOADED_STAGE);
        this.pollUntil(() -> second.getAwaitedPeers(LOADED_STAGE).equals(List.of(second.getMessages().getLocalPeer())));

        Assertions.assertFalse(first.isPassed(LOADED_STAGE));

        this.messages.get(0).removePeer(second.getMessages().getLocalPeer());

        Assertions.assertTrue(first.isPassed(LOADED_STAGE), "a removed participant no longer holds a stage");
    }

    @Test
    void the_barrier_never_drops_a_participant_itself() throws IOException {
        this.openMachines();

        StartBarrier first = this.barriers.get(0);
        StartBarrier second = this.barriers.get(1);
        StartBarrier third = this.barriers.get(2);

        first.report(READY_STAGE);
        second.report(READY_STAGE);

        for (long elapsed = 0; elapsed < SILENT_MILLIS; elapsed += ROUND_MILLIS) {
            this.pollAll();
        }

        Assertions.assertFalse(first.isPassed(READY_STAGE));
        Assertions.assertEquals(List.of(third.getMessages().getLocalPeer()), first.getAwaitedPeers(READY_STAGE));
        Assertions.assertTrue(first.getWaitingMillis(READY_STAGE) >= SILENT_MILLIS);

        third.report(READY_STAGE);
        this.pollUntil(() -> first.isPassed(READY_STAGE) && second.isPassed(READY_STAGE) && third.isPassed(READY_STAGE));

        Assertions.assertThrows(IllegalArgumentException.class, () -> first.report(""));
        Assertions.assertThrows(IllegalArgumentException.class, () -> first.report("x".repeat(StartBarrier.MAXIMUM_STAGE_LENGTH + 1)));
    }

    private void openMachines() throws IOException {
        List<DatagramEndpoint> endpoints = new ArrayList<>();
        List<PeerRoute<InetSocketAddress>> routes = new ArrayList<>();

        for (int index = 0; index < PARTICIPANT_COUNT; index++) {
            DatagramEndpoint endpoint = this.network.open();

            endpoints.add(endpoint);
            routes.add(new PeerRoute<>(new LockstepPeer(index), endpoint.getLocalAddress()));
        }

        for (int index = 0; index < PARTICIPANT_COUNT; index++) {
            DelayedDatagramLink<InetSocketAddress> link = new DelayedDatagramLink<>(endpoints.get(index), this.clock, LINK_SEED + index,
                                                                                    new LinkConditions(LATENCY_MILLIS, JITTER_MILLIS, LOSS_PERCENT));
            PeerMessages<InetSocketAddress> machine = new PeerMessages<>(link, this.clock, routes, routes.get(index).getPeer());

            this.messages.add(machine);
            this.barriers.add(new StartBarrier(machine, this.clock));
        }
    }

    private void pollAll() throws IOException {
        for (int index = 0; index < PARTICIPANT_COUNT; index++) {
            this.messages.get(index).poll();
            this.barriers.get(index).poll();
        }

        this.clock.advance(ROUND_MILLIS);
    }

    private void pollUntil(@NotNull Condition condition) throws IOException {
        for (int round = 0; round < ROUND_LIMIT && !condition.isMet(); round++) {
            this.pollAll();
        }

        Assertions.assertTrue(condition.isMet(), "the machines did not get there in time");
    }
}
