package org.fogofwarlabs.sc4j.engine.lockstep;

import org.fogofwarlabs.sc4j.engine.session.TickInputTransport;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the in-memory lockstep transport and the turn exchange over it: the all-turns barrier, the execution order of the participants, the
 * turns kept in transit, also topped up without receiving, a departure that the others stop waiting for once its turns were received, and a
 * disconnected participant that is overdue and then dropped by the agreement of the others at the same turn step.
 */
final class InMemoryLockstepNetworkTest {
    private static final int LATENCY_TURNS = 2;

    private static final long OVERDUE_MILLIS = 100L;
    private static final long DROP_MILLIS = 1000L;
    private static final long ROUND_MILLIS = 20L;

    private static final int STEPS_BEFORE_DISCONNECT = 6;
    private static final int ROUND_LIMIT = 1000;
    private static final int NOT_REPORTED = -1;

    private static @NotNull String describe(@NotNull List<@NotNull PeerTurn> turns) {
        StringBuilder text = new StringBuilder();

        for (PeerTurn turn : turns) {
            text.append(turn.getPeer().getNumber()).append('=').append(turn.getTurn().length == 0 ? "-" : String.valueOf(turn.getTurn()[0]))
                .append(' ');
        }

        return text.toString().trim();
    }

    @Test
    void exchange_should_keep_the_latency_in_transit_and_wait_for_every_participant() {
        LockstepPeer first = new LockstepPeer(4);
        LockstepPeer second = new LockstepPeer(1);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(first, second));
        byte[] next = {10};
        TurnExchange firstExchange = new TurnExchange(network.getTransport(first), () -> new byte[]{next[0]++});
        TurnExchange secondExchange = new TurnExchange(network.getTransport(second), () -> new byte[]{(byte) -next[0]});

        Assertions.assertNull(firstExchange.exchange(LATENCY_TURNS));
        Assertions.assertEquals(LATENCY_TURNS, network.getTransport(first).getTurnsInTransit());
        Assertions.assertNull(firstExchange.exchange(LATENCY_TURNS));

        List<PeerTurn> secondTurns = secondExchange.exchange(LATENCY_TURNS);
        List<PeerTurn> firstTurns = firstExchange.exchange(LATENCY_TURNS);

        Assertions.assertNotNull(secondTurns);
        Assertions.assertNotNull(firstTurns);
        Assertions.assertEquals("4=10 1=-12", describe(firstTurns));
        Assertions.assertEquals(describe(firstTurns), describe(secondTurns));
        Assertions.assertEquals(LATENCY_TURNS, network.getTransport(first).getTurnsInTransit());
        Assertions.assertEquals(LATENCY_TURNS, network.getTransport(second).getTurnsInTransit());
    }

    @Test
    void send_missing_turns_should_top_the_turns_in_transit_up_without_receiving() {
        LockstepPeer first = new LockstepPeer(4);
        LockstepPeer second = new LockstepPeer(1);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(first, second));
        byte[] next = {10};
        TurnExchange firstExchange = new TurnExchange(network.getTransport(first), () -> new byte[]{next[0]++});
        TurnExchange secondExchange = new TurnExchange(network.getTransport(second), () -> new byte[]{(byte) -next[0]});

        Assertions.assertEquals(LATENCY_TURNS, firstExchange.sendMissingTurns(LATENCY_TURNS));
        Assertions.assertEquals(0, firstExchange.sendMissingTurns(LATENCY_TURNS), "the turns are in transit already");
        Assertions.assertEquals(LATENCY_TURNS, network.getTransport(first).getTurnsInTransit());

        List<PeerTurn> secondTurns = secondExchange.exchange(LATENCY_TURNS);

        Assertions.assertNotNull(secondTurns);
        Assertions.assertEquals("4=10 1=-12", describe(secondTurns), "the turns sent without receiving count as the first ones");
    }

    @Test
    void receive_turns_should_stop_waiting_for_a_participant_once_its_turns_after_leaving_were_received() {
        LockstepPeer first = new LockstepPeer(0);
        LockstepPeer second = new LockstepPeer(1);
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(List.of(first, second));
        LockstepTransport leaving = network.getTransport(second);
        LockstepTransport staying = network.getTransport(first);

        leaving.sendTurn(new byte[]{1});
        leaving.leave(DepartureReason.NONE);
        staying.sendTurn(new byte[]{2});
        staying.sendTurn(new byte[]{3});

        List<PeerTurn> withDeparted = staying.receiveTurns();

        Assertions.assertNotNull(withDeparted);
        Assertions.assertEquals("0=2 1=1", describe(withDeparted));

        List<PeerTurn> alone = staying.receiveTurns();

        Assertions.assertNotNull(alone);
        Assertions.assertEquals("0=3", describe(alone));
        Assertions.assertThrows(IllegalStateException.class, () -> leaving.sendTurn(new byte[0]));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new InMemoryLockstepNetwork(List.of(first, new LockstepPeer(0))));
    }

    @Test
    void a_disconnected_participant_is_overdue_then_dropped_by_the_others_at_the_same_turn_step() {
        long[] now = {0L};
        List<LockstepPeer> peers = List.of(new LockstepPeer(0), new LockstepPeer(1), new LockstepPeer(2));
        InMemoryLockstepNetwork network = new InMemoryLockstepNetwork(peers, () -> now[0], OVERDUE_MILLIS, DROP_MILLIS);
        LockstepPeer silent = peers.get(2);
        List<TurnExchange> exchanges = new ArrayList<>();
        int[] steps = new int[peers.size()];
        int[] departureSteps = {NOT_REPORTED, NOT_REPORTED};
        boolean overdue = false;

        for (LockstepPeer peer : peers) {
            byte[] turn = {(byte) peer.getNumber()};

            exchanges.add(new TurnExchange(network.getTransport(peer), () -> turn));
        }

        for (int round = 0; round < ROUND_LIMIT && (departureSteps[0] == NOT_REPORTED || departureSteps[1] == NOT_REPORTED); round++) {
            for (int index = 0; index < peers.size(); index++) {
                boolean connected = index != silent.getNumber() || steps[index] < STEPS_BEFORE_DISCONNECT;

                if (connected && exchanges.get(index).exchange(LATENCY_TURNS) != null) {
                    steps[index]++;
                }

                if (index != silent.getNumber()) {
                    TickInputTransport transport = network.getTransport(peers.get(index));
                    WaitingState waiting = transport.getWaitingState();

                    Assertions.assertNotNull(waiting);

                    overdue |= waiting.getOverduePeers().contains(silent);

                    for (PeerDeparture departure : transport.takeDepartures()) {
                        Assertions.assertSame(silent, departure.getPeer());
                        Assertions.assertEquals(DepartureKind.DROPPED, departure.getKind());
                        departureSteps[index] = steps[index];
                    }
                }
            }

            if (steps[silent.getNumber()] == STEPS_BEFORE_DISCONNECT) {
                network.disconnect(silent);
            }

            now[0] += ROUND_MILLIS;
        }

        Assertions.assertTrue(overdue, "the silent participant is overdue before its drop");
        Assertions.assertNotEquals(NOT_REPORTED, departureSteps[0], "the first participant drops the silent one");
        Assertions.assertEquals(departureSteps[0], departureSteps[1], "both remaining participants report the drop at the same turn step");
        Assertions.assertEquals(STEPS_BEFORE_DISCONNECT + LATENCY_TURNS + 1, departureSteps[0],
                                "every turn the silent participant sent runs; the drop comes with the first step without its turn");
        Assertions.assertNull(network.getTransport(silent).getLocalDeparture(), "a disconnected participant learns nothing");
    }
}
