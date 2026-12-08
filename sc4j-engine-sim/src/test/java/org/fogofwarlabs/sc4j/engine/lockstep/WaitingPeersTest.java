package org.fogofwarlabs.sc4j.engine.lockstep;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the waiting state of the all-turns barrier: awaited participants keep the time they were first awaited, become overdue, count down
 * to their drop, and a person can drop an overdue participant early. A policy that holds the countdown keeps its value and delays the drop by
 * the held time, a person's drop still works while it holds, and the connection state of each participant is the transport's.
 */
final class WaitingPeersTest {
    private static final long OVERDUE_MILLIS = 100L;
    private static final long DROP_MILLIS = 500L;
    private static final long HOLD_MILLIS = 300L;

    @Test
    void awaited_peers_become_overdue_and_are_dropped_after_the_drop_time() {
        LockstepPeer first = new LockstepPeer(0);
        LockstepPeer second = new LockstepPeer(1);
        WaitingPeers waiting = new WaitingPeers(OVERDUE_MILLIS, DROP_MILLIS);

        waiting.update(List.of(first), 1000L);
        waiting.update(List.of(first, second), 1050L);

        Assertions.assertEquals(List.of(first, second), waiting.getAwaitedPeers());
        Assertions.assertEquals(List.of(), waiting.getOverduePeers());
        Assertions.assertEquals(-1L, waiting.getCountdownMillis());

        waiting.update(List.of(first, second), 1120L);

        Assertions.assertEquals(List.of(first), waiting.getOverduePeers());
        Assertions.assertEquals(380L, waiting.getCountdownMillis());
        Assertions.assertEquals(List.of(), waiting.takeDueDrops());

        waiting.update(List.of(first, second), 1500L);

        Assertions.assertEquals(List.of(first), waiting.takeDueDrops());
        Assertions.assertEquals(List.of(second), waiting.getAwaitedPeers());
        Assertions.assertEquals(50L, waiting.getCountdownMillis());

        waiting.clear();

        Assertions.assertFalse(waiting.isWaiting());
    }

    @Test
    void request_drop_should_drop_only_an_overdue_peer_at_the_next_take() {
        LockstepPeer first = new LockstepPeer(0);
        LockstepPeer second = new LockstepPeer(1);
        WaitingPeers waiting = new WaitingPeers(OVERDUE_MILLIS, DROP_MILLIS);

        waiting.update(List.of(first), 0L);
        waiting.update(List.of(first, second), OVERDUE_MILLIS);

        Assertions.assertTrue(waiting.requestDrop(first));
        Assertions.assertFalse(waiting.requestDrop(second));
        Assertions.assertEquals(List.of(first), waiting.takeDueDrops());

        waiting.update(List.of(), OVERDUE_MILLIS + 1L);

        Assertions.assertFalse(waiting.isWaiting());
        Assertions.assertThrows(IllegalArgumentException.class, () -> new WaitingPeers(DROP_MILLIS, OVERDUE_MILLIS));
    }

    @Test
    void update_should_start_new_awaited_peers_at_the_wait_start() {
        LockstepPeer first = new LockstepPeer(0);
        LockstepPeer second = new LockstepPeer(1);
        WaitingPeers waiting = new WaitingPeers(OVERDUE_MILLIS, DROP_MILLIS);

        waiting.update(List.of(first), 0L, OVERDUE_MILLIS - 1L);

        Assertions.assertEquals(List.of(), waiting.getOverduePeers());

        waiting.update(List.of(first, second), OVERDUE_MILLIS - 1L, OVERDUE_MILLIS);

        Assertions.assertEquals(List.of(first), waiting.getOverduePeers());
        Assertions.assertEquals(DROP_MILLIS - OVERDUE_MILLIS, waiting.getCountdownMillis());
    }

    @Test
    void a_holding_policy_should_keep_the_countdown_and_still_drop_on_request() {
        LockstepPeer first = new LockstepPeer(0);
        LockstepPeer second = new LockstepPeer(1);
        WaitingPeers waiting = new WaitingPeers(OVERDUE_MILLIS, DROP_MILLIS);
        List<Long> asked = new ArrayList<>();

        waiting.setWaitPolicy((state, waitedMillis) -> {
            asked.add(waitedMillis);

            return waitedMillis < HOLD_MILLIS;
        });
        waiting.update(List.of(first, second), 0L, 50L);
        waiting.update(List.of(first, second), 0L, 200L);

        Assertions.assertEquals(DROP_MILLIS - OVERDUE_MILLIS, waiting.getCountdownMillis(), "the held countdown keeps its value");

        waiting.update(List.of(first, second), 0L, 250L);

        Assertions.assertEquals(DROP_MILLIS - OVERDUE_MILLIS, waiting.getCountdownMillis());
        Assertions.assertEquals(List.of(200L, 250L), asked, "the policy is asked only while a participant is overdue");
        Assertions.assertTrue(waiting.requestDrop(second));
        Assertions.assertEquals(List.of(second), waiting.takeDueDrops());

        waiting.update(List.of(first), 0L, 350L);

        Assertions.assertEquals(DROP_MILLIS - 200L, waiting.getCountdownMillis(), "the countdown runs again once the policy lets it");

        waiting.update(List.of(first), 0L, 600L);

        Assertions.assertEquals(List.of(), waiting.takeDueDrops());

        waiting.update(List.of(first), 0L, 650L);

        Assertions.assertEquals(List.of(first), waiting.takeDueDrops(), "the drop comes later by the held time");
    }

    @Test
    void connection_state_should_be_the_transports() {
        LockstepPeer first = new LockstepPeer(0);
        LockstepPeer second = new LockstepPeer(1);
        WaitingPeers plain = new WaitingPeers(OVERDUE_MILLIS, DROP_MILLIS);
        WaitingPeers told = new WaitingPeers(OVERDUE_MILLIS, DROP_MILLIS,
                                             peer -> peer == second ? ConnectionState.DISCONNECTED : ConnectionState.CONNECTING);

        Assertions.assertEquals(ConnectionState.CONNECTED, plain.getConnectionState(second));
        Assertions.assertEquals(ConnectionState.CONNECTING, told.getConnectionState(first));
        Assertions.assertEquals(ConnectionState.DISCONNECTED, told.getConnectionState(second));
        Assertions.assertSame(WaitPolicy.NEVER_HOLDS, plain.getWaitPolicy());
    }
}
