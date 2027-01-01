package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;

/**
 * Tests the join target of a launch: an address, a host name to look up, a port alone, or a Beacon.Link room, named by its id or by a room a search
 * found.
 */
final class JoinTargetTest {
    private static final long CONNECTION = 0x1234L;
    private static final long ROOM_NUMBER = 0x2AL;

    private static @NotNull FoundRoom<LinkParticipant> createRoom(byte keyByte, long number) {
        byte[] key = new byte[LinkPlayer.KEY_LENGTH];

        Arrays.fill(key, keyByte);

        return new FoundRoom<>(LinkParticipant.of(LinkPlayer.of(key), CONNECTION), number, new RoomDescription("Room", "Map", 1, 2));
    }


    @Test
    void parse_should_read_addresses_and_beacon_link_rooms() {
        JoinTarget address = JoinTarget.parse("192.168.0.7:6113");
        JoinTarget wideAddress = JoinTarget.parse("[::1]:6114");
        JoinTarget port = JoinTarget.parse("6112");
        JoinTarget room = JoinTarget.parse("beaconlink:room-7");

        Assertions.assertEquals(NetworkAddress.parse("192.168.0.7", 6113), address.findAddress());
        Assertions.assertEquals(NetworkAddress.parse("::1", 6114), wideAddress.findAddress());
        Assertions.assertEquals(NetworkAddress.ofLoopback(6112), port.findAddress());
        Assertions.assertNull(room.findAddress());
        Assertions.assertEquals("room-7", room.findBeaconLinkRoom());
        Assertions.assertEquals("beaconlink:room-7", room.toString());
        Assertions.assertThrows(IllegalArgumentException.class, () -> JoinTarget.parse("localhost"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> JoinTarget.parse("localhost:70000"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> JoinTarget.parse("beaconlink: "));
    }

    @Test
    void look_up_should_find_the_address_of_a_host_name() throws IOException {
        JoinTarget name = JoinTarget.parse("localhost:6112");
        JoinTarget address = JoinTarget.parse("192.168.0.7:6113");
        JoinTarget room = JoinTarget.parse("beaconlink:room-7");

        Assertions.assertNull(name.findAddress(), "parsing a host name looks nothing up");
        Assertions.assertEquals("localhost:6112", name.toString());
        Assertions.assertEquals(NetworkAddress.ofLoopback(6112), name.lookUp().findAddress());
        Assertions.assertSame(address, address.lookUp());
        Assertions.assertSame(room, room.lookUp());
        Assertions.assertThrows(IOException.class, () -> JoinTarget.parse("no-such-host.invalid:6112").lookUp());
    }

    @Test
    void a_found_beacon_link_room_should_be_named_by_its_host_and_number() {
        FoundRoom<LinkParticipant> room = createRoom((byte) 1, ROOM_NUMBER);
        JoinTarget target = JoinTarget.parse(JoinTarget.ofBeaconLinkRoom(room).toString());

        Assertions.assertTrue(target.isBeaconLinkRoom(room), "the text form names the room");
        Assertions.assertFalse(target.isBeaconLinkRoom(createRoom((byte) 1, ROOM_NUMBER + 1)), "another room of the host");
        Assertions.assertFalse(target.isBeaconLinkRoom(createRoom((byte) 2, ROOM_NUMBER)), "another host");
        Assertions.assertFalse(JoinTarget.parse("localhost:6112").isBeaconLinkRoom(room), "an address names no Beacon.Link room");
    }
}
