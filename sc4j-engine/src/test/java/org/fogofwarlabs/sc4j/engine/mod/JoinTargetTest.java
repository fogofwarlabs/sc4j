package org.fogofwarlabs.sc4j.engine.mod;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Tests the join target of a launch: an address on this computer or another, a port alone, or a Beacon.Link room.
 */
final class JoinTargetTest {
    @Test
    void parse_should_read_addresses_and_beacon_link_rooms() {
        JoinTarget address = JoinTarget.parse("localhost:6112");
        JoinTarget port = JoinTarget.parse("6112");
        JoinTarget room = JoinTarget.parse("beaconlink:room-7");

        Assertions.assertNotNull(address.findAddress());
        Assertions.assertEquals("localhost", address.findAddress().getHostString());
        Assertions.assertEquals(6112, address.findAddress().getPort());
        Assertions.assertNotNull(port.findAddress());
        Assertions.assertEquals(JoinTarget.LOOPBACK_HOST, port.findAddress().getHostString());
        Assertions.assertNull(room.findAddress());
        Assertions.assertEquals("room-7", room.findBeaconLinkRoom());
        Assertions.assertEquals("beaconlink:room-7", room.toString());
        Assertions.assertThrows(IllegalArgumentException.class, () -> JoinTarget.parse("localhost"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> JoinTarget.parse("localhost:70000"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> JoinTarget.parse("beaconlink: "));
    }
}