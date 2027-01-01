package org.fogofwarlabs.sc4j.engine.session;

import org.fogofwarlabs.sc4j.engine.lockstep.*;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Tests the calls of the listeners of {@link NetworkEvents} and its number of desyncs.
 */
final class NetworkEventsTest {
    @Test
    void the_added_listeners_are_called_in_order_for_every_desync_and_departure() {
        NetworkEvents events = new NetworkEvents();
        LockstepPeer peer = new LockstepPeer(1);
        SyncMismatch mismatch = SyncMismatch.ofNoLocalValue(peer, 4, 1L);
        PeerDeparture departure = new PeerDeparture(peer, DepartureKind.DROPPED, DepartureReason.NONE);
        List<String> calls = new ArrayList<>();
        DesyncListener removedDesyncListener = (reported, tick, count) -> calls.add("removed");
        PeerDepartureListener removedDepartureListener = (reported, tick) -> calls.add("removed");

        events.addDesyncListener((reported, tick, count) -> calls.add("first " + reported.getTick() + " " + tick + " " + count));
        events.addDesyncListener(removedDesyncListener);
        events.addDesyncListener((reported, tick, count) -> calls.add("second " + count));
        events.removeDesyncListener(removedDesyncListener);
        events.addDepartureListener((reported, tick) -> calls.add("first " + reported.getKind() + " " + tick));
        events.addDepartureListener(removedDepartureListener);
        events.addDepartureListener((reported, tick) -> calls.add("second " + tick));
        events.removeDepartureListener(removedDepartureListener);

        Assertions.assertEquals(0, events.getDesyncCount());

        events.onDesynced(mismatch, 6, 1);
        events.onDesynced(mismatch, 7, 2);
        events.onDeparted(departure, 8);

        Assertions.assertEquals(List.of("first 4 6 1", "second 1", "first 4 7 2", "second 2", "first DROPPED 8", "second 8"), calls);
        Assertions.assertEquals(2, events.getDesyncCount());
    }
}
