package org.fogofwarlabs.sc4j.engine.lockstep;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tests the waiting state of the all-turns barrier. Awaited participants keep the time they were first awaited, become overdue and count down
 * to their drop; a person can drop an overdue participant early. Each overdue participant tells the time until a person may drop it and until
 * it is dropped by itself.
 * <p>
 * With the engine standard times a silent connected participant may be dropped by a person after 20 seconds and is never dropped by itself. A
 * reconnecting one is held up to 90 seconds. A disconnected one may be dropped at once and is dropped after 60 seconds. A participant whose
 * connection changes takes the times of its new state.
 * <p>
 * A policy that holds the countdown keeps its value and delays the drop by the held time; a person's drop still works while it holds.
 */
final class WaitingPeersTest {
    private static final long OVERDUE_MILLIS = 100L;
    private static final long DROP_MILLIS = 500L;
    private static final long HOLD_MILLIS = 300L;
    private static final @NotNull WaitingTimes UNIFORM_TIMES = new WaitingTimes(OVERDUE_MILLIS, 0L, DROP_MILLIS);

    private static final long LONG_WAIT_MILLIS = 600_000L;
    private static final long STANDARD_HOLD_MILLIS = 12_000L;

    private static @NotNull WaitingPeers createStandard(@NotNull Map<@NotNull LockstepPeer, @NotNull ConnectionState> connections) {
        return new WaitingPeers(WaitingTimes.STANDARD, connections::get);
    }

    @Test
    void awaited_peers_become_overdue_and_are_dropped_after_the_drop_time() {
        LockstepPeer first = new LockstepPeer(0);
        LockstepPeer second = new LockstepPeer(1);
        WaitingPeers waiting = new WaitingPeers(UNIFORM_TIMES);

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
        WaitingPeers waiting = new WaitingPeers(UNIFORM_TIMES);

        waiting.update(List.of(first), 0L);
        waiting.update(List.of(first, second), OVERDUE_MILLIS);

        Assertions.assertTrue(waiting.requestDrop(first));
        Assertions.assertFalse(waiting.requestDrop(second));
        Assertions.assertEquals(List.of(first), waiting.takeDueDrops());

        waiting.update(List.of(), OVERDUE_MILLIS + 1L);

        Assertions.assertFalse(waiting.isWaiting());
    }

    @Test
    void update_should_start_new_awaited_peers_at_the_wait_start() {
        LockstepPeer first = new LockstepPeer(0);
        LockstepPeer second = new LockstepPeer(1);
        WaitingPeers waiting = new WaitingPeers(UNIFORM_TIMES);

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
        WaitingPeers waiting = new WaitingPeers(UNIFORM_TIMES);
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
        WaitingPeers plain = new WaitingPeers(UNIFORM_TIMES);
        WaitingPeers told = new WaitingPeers(UNIFORM_TIMES, peer -> peer == second ? ConnectionState.DISCONNECTED : ConnectionState.CONNECTING);

        Assertions.assertEquals(ConnectionState.CONNECTED, plain.getConnectionState(second));
        Assertions.assertEquals(ConnectionState.CONNECTING, told.getConnectionState(first));
        Assertions.assertEquals(ConnectionState.DISCONNECTED, told.getConnectionState(second));
        Assertions.assertSame(WaitPolicy.NEVER_HOLDS, plain.getWaitPolicy());
        Assertions.assertSame(UNIFORM_TIMES, plain.getTimes());
    }

    @Test
    void standard_times_let_a_person_drop_a_silent_connected_peer_after_20_seconds_and_never_drop_it() {
        LockstepPeer peer = new LockstepPeer(0);
        WaitingPeers waiting = createStandard(Map.of(peer, ConnectionState.CONNECTED));

        waiting.update(List.of(peer), 0L, WaitingTimes.STANDARD_OVERDUE_MILLIS - 1L);

        Assertions.assertEquals(-1L, waiting.getCountdownMillis(), "no dialog before the overdue time");

        waiting.update(List.of(peer), 0L, WaitingTimes.STANDARD_OVERDUE_MILLIS);

        Assertions.assertEquals(List.of(peer), waiting.getOverduePeers());
        Assertions.assertEquals(WaitingTimes.STANDARD_CONNECTED_DROP_REQUEST_MILLIS - WaitingTimes.STANDARD_OVERDUE_MILLIS,
                                waiting.getCountdownMillis(), "the countdown runs to the time a person may drop");
        Assertions.assertFalse(waiting.requestDrop(peer));

        waiting.update(List.of(peer), 0L, WaitingTimes.STANDARD_CONNECTED_DROP_REQUEST_MILLIS - 1L);

        Assertions.assertFalse(waiting.requestDrop(peer));
        Assertions.assertEquals(1L, waiting.getCountdownMillis());

        waiting.update(List.of(peer), 0L, LONG_WAIT_MILLIS);

        Assertions.assertEquals(0L, waiting.getCountdownMillis(), "the countdown stops at 0");
        Assertions.assertEquals(List.of(), waiting.takeDueDrops(), "a connected participant is never dropped by itself");
        Assertions.assertTrue(waiting.requestDrop(peer));
        Assertions.assertEquals(List.of(peer), waiting.takeDueDrops());
    }

    @Test
    void standard_times_hold_a_reconnecting_peer_up_to_90_seconds_and_let_a_person_drop_it_at_once() {
        LockstepPeer held = new LockstepPeer(0);
        LockstepPeer dropped = new LockstepPeer(1);
        WaitingPeers waiting = createStandard(Map.of(held, ConnectionState.CONNECTING, dropped, ConnectionState.CONNECTING));

        waiting.update(List.of(held, dropped), 0L, WaitingTimes.STANDARD_OVERDUE_MILLIS - 1L);

        Assertions.assertFalse(waiting.requestDrop(dropped), "a participant that is not overdue cannot be dropped");

        waiting.update(List.of(held, dropped), 0L, WaitingTimes.STANDARD_OVERDUE_MILLIS);

        Assertions.assertEquals(WaitingTimes.STANDARD_CONNECTING_DROP_MILLIS - WaitingTimes.STANDARD_OVERDUE_MILLIS, waiting.getCountdownMillis());
        Assertions.assertTrue(waiting.requestDrop(dropped));
        Assertions.assertEquals(List.of(dropped), waiting.takeDueDrops());

        waiting.update(List.of(held), 0L, WaitingTimes.STANDARD_CONNECTING_DROP_MILLIS - 1L);

        Assertions.assertEquals(List.of(), waiting.takeDueDrops());

        waiting.update(List.of(held), 0L, WaitingTimes.STANDARD_CONNECTING_DROP_MILLIS);

        Assertions.assertEquals(List.of(held), waiting.takeDueDrops());
    }

    @Test
    void standard_times_let_a_person_drop_a_disconnected_peer_at_once_and_drop_it_after_60_seconds() {
        LockstepPeer kept = new LockstepPeer(0);
        LockstepPeer dropped = new LockstepPeer(1);
        WaitingPeers waiting = createStandard(Map.of(kept, ConnectionState.DISCONNECTED, dropped, ConnectionState.DISCONNECTED));

        waiting.update(List.of(kept, dropped), 0L, WaitingTimes.STANDARD_OVERDUE_MILLIS);

        Assertions.assertEquals(WaitingTimes.STANDARD_DISCONNECTED_DROP_MILLIS - WaitingTimes.STANDARD_OVERDUE_MILLIS,
                                waiting.getCountdownMillis(), "the countdown runs to the drop");
        Assertions.assertTrue(waiting.requestDrop(dropped));
        Assertions.assertEquals(List.of(dropped), waiting.takeDueDrops());

        waiting.update(List.of(kept), 0L, WaitingTimes.STANDARD_DISCONNECTED_DROP_MILLIS - 1L);

        Assertions.assertEquals(List.of(), waiting.takeDueDrops());

        waiting.update(List.of(kept), 0L, WaitingTimes.STANDARD_DISCONNECTED_DROP_MILLIS);

        Assertions.assertEquals(List.of(kept), waiting.takeDueDrops());
    }

    @Test
    void per_peer_countdowns_tell_when_a_person_may_drop_a_peer_and_when_it_is_dropped() {
        LockstepPeer connected = new LockstepPeer(0);
        LockstepPeer lost = new LockstepPeer(1);
        LockstepPeer late = new LockstepPeer(2);
        WaitingPeers waiting = createStandard(Map.of(connected, ConnectionState.CONNECTED, lost, ConnectionState.DISCONNECTED,
                                                     late, ConnectionState.CONNECTED));
        long overdueMillis = WaitingTimes.STANDARD_OVERDUE_MILLIS;
        long dropRequestMillis = WaitingTimes.STANDARD_CONNECTED_DROP_REQUEST_MILLIS;

        waiting.update(List.of(connected, lost), 0L, overdueMillis);
        waiting.update(List.of(connected, lost, late), overdueMillis, overdueMillis);

        Assertions.assertEquals(dropRequestMillis - overdueMillis, waiting.getDropRequestCountdownMillis(connected));
        Assertions.assertEquals(WaitingState.NO_COUNTDOWN, waiting.getDropCountdownMillis(connected), "a connected peer is never dropped by itself");
        Assertions.assertFalse(waiting.canRequestDrop(connected));
        Assertions.assertEquals(0L, waiting.getDropRequestCountdownMillis(lost));
        Assertions.assertEquals(WaitingTimes.STANDARD_DISCONNECTED_DROP_MILLIS - overdueMillis, waiting.getDropCountdownMillis(lost));
        Assertions.assertTrue(waiting.canRequestDrop(lost));
        Assertions.assertEquals(WaitingState.NO_COUNTDOWN, waiting.getDropRequestCountdownMillis(late), "a peer that is not overdue has none");
        Assertions.assertEquals(WaitingState.NO_COUNTDOWN, waiting.getDropCountdownMillis(late));
        Assertions.assertFalse(waiting.canRequestDrop(late));
        Assertions.assertEquals(WaitingState.NO_COUNTDOWN, waiting.getDropRequestCountdownMillis(new LockstepPeer(3)), "nor one not awaited");
        Assertions.assertEquals(dropRequestMillis - overdueMillis, waiting.getCountdownMillis(), "the least next time of the overdue peers");

        waiting.update(List.of(connected, lost, late), overdueMillis, dropRequestMillis);

        Assertions.assertTrue(waiting.canRequestDrop(connected));
        Assertions.assertEquals(WaitingTimes.STANDARD_DISCONNECTED_DROP_MILLIS - dropRequestMillis, waiting.getDropCountdownMillis(lost));
        Assertions.assertEquals(overdueMillis, waiting.getDropRequestCountdownMillis(late));
        Assertions.assertEquals(0L, waiting.getCountdownMillis(), "a peer a person may drop and that is never dropped by itself counts 0");
    }

    @Test
    void a_connection_state_change_during_the_wait_takes_the_new_states_times_from_the_same_start() {
        LockstepPeer early = new LockstepPeer(0);
        LockstepPeer late = new LockstepPeer(1);
        Map<LockstepPeer, ConnectionState> connections = new HashMap<>(Map.of(early, ConnectionState.CONNECTED, late, ConnectionState.CONNECTED));
        WaitingPeers waiting = createStandard(connections);
        long lostMillis = WaitingTimes.STANDARD_DISCONNECTED_DROP_MILLIS / 2;

        waiting.update(List.of(early), 0L, lostMillis);

        Assertions.assertEquals(0L, waiting.getCountdownMillis());
        Assertions.assertEquals(List.of(), waiting.takeDueDrops());

        connections.put(early, ConnectionState.DISCONNECTED);
        waiting.update(List.of(early), 0L, lostMillis + 1L);

        Assertions.assertEquals(WaitingTimes.STANDARD_DISCONNECTED_DROP_MILLIS - lostMillis - 1L, waiting.getCountdownMillis(),
                                "the countdown runs to the disconnected drop, counted from the first wait");
        Assertions.assertEquals(List.of(), waiting.takeDueDrops());

        connections.put(early, ConnectionState.CONNECTING);
        waiting.update(List.of(early), 0L, WaitingTimes.STANDARD_DISCONNECTED_DROP_MILLIS);

        Assertions.assertEquals(List.of(), waiting.takeDueDrops(), "a reconnecting participant is held longer");

        connections.put(early, ConnectionState.DISCONNECTED);
        waiting.update(List.of(early), 0L, WaitingTimes.STANDARD_DISCONNECTED_DROP_MILLIS + 1L);

        Assertions.assertEquals(List.of(early), waiting.takeDueDrops(), "the connection lost again drops at once past 60 seconds");

        waiting.update(List.of(late), lostMillis, lostMillis + WaitingTimes.STANDARD_DISCONNECTED_DROP_MILLIS + 1L);

        Assertions.assertEquals(List.of(), waiting.takeDueDrops(), "a connected participant stays past 60 seconds");

        connections.put(late, ConnectionState.DISCONNECTED);
        waiting.update(List.of(late), lostMillis, lostMillis + WaitingTimes.STANDARD_DISCONNECTED_DROP_MILLIS + 2L);

        Assertions.assertEquals(List.of(late), waiting.takeDueDrops(), "a long wait drops a participant once its connection is lost");
    }

    @Test
    void a_holding_policy_should_delay_the_standard_drop_of_a_disconnected_peer_by_the_held_time() {
        LockstepPeer peer = new LockstepPeer(0);
        WaitingPeers waiting = createStandard(Map.of(peer, ConnectionState.DISCONNECTED));
        long countdownMillis = WaitingTimes.STANDARD_DISCONNECTED_DROP_MILLIS - WaitingTimes.STANDARD_OVERDUE_MILLIS;
        long lastHeldMillis = STANDARD_HOLD_MILLIS - 1L;
        long heldMillis = lastHeldMillis - WaitingTimes.STANDARD_OVERDUE_MILLIS;

        waiting.setWaitPolicy((state, waitedMillis) -> waitedMillis < STANDARD_HOLD_MILLIS);
        waiting.update(List.of(peer), 0L, WaitingTimes.STANDARD_OVERDUE_MILLIS);
        waiting.update(List.of(peer), 0L, lastHeldMillis);

        Assertions.assertEquals(countdownMillis, waiting.getCountdownMillis(), "the held countdown keeps its value");

        waiting.update(List.of(peer), 0L, WaitingTimes.STANDARD_DISCONNECTED_DROP_MILLIS + heldMillis - 1L);

        Assertions.assertEquals(List.of(), waiting.takeDueDrops());
        Assertions.assertEquals(1L, waiting.getCountdownMillis());

        waiting.update(List.of(peer), 0L, WaitingTimes.STANDARD_DISCONNECTED_DROP_MILLIS + heldMillis);

        Assertions.assertEquals(List.of(peer), waiting.takeDueDrops(), "the drop comes later by the held time");
    }

    @Test
    void waiting_times_reject_a_drop_before_the_overdue_or_the_drop_request_time() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new WaitingTimes(DROP_MILLIS, 0L, OVERDUE_MILLIS));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new WaitingTimes(-1L, 0L, DROP_MILLIS));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new WaitingTimes(OVERDUE_MILLIS, -1L, DROP_MILLIS));
        Assertions.assertThrows(IllegalArgumentException.class,
                                () -> UNIFORM_TIMES.withDropTimes(ConnectionState.CONNECTING, DROP_MILLIS + 1L, DROP_MILLIS));

        WaitingTimes never = UNIFORM_TIMES.withDropTimes(ConnectionState.CONNECTED, DROP_MILLIS, WaitingTimes.NEVER);

        Assertions.assertEquals(WaitingTimes.NEVER, never.getDropMillis(ConnectionState.CONNECTED));
        Assertions.assertEquals(DROP_MILLIS, never.getDropRequestMillis(ConnectionState.CONNECTED));
        Assertions.assertEquals(DROP_MILLIS, never.getDropMillis(ConnectionState.DISCONNECTED), "the other states keep their times");
        Assertions.assertEquals(DROP_MILLIS, UNIFORM_TIMES.getDropMillis(ConnectionState.CONNECTED), "the times themselves do not change");
    }
}
