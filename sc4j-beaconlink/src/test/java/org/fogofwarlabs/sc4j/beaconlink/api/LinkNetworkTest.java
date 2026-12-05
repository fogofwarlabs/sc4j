package org.fogofwarlabs.sc4j.beaconlink.api;

import org.fogofwarlabs.sc4j.beaconlink.api.community.PlayerStatus;
import org.fogofwarlabs.sc4j.beaconlink.api.community.RecordingBeaconLink;
import org.fogofwarlabs.sc4j.beaconlink.api.community.RecordingCommunitySession;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Tests that a Beacon.Link game network reads its session's overlay only when it carries datagrams, so that a session without an overlay backs
 * a network and its room directory.
 */
final class LinkNetworkTest {
    private static final int SELF_KEY = 7;

    @Test
    void a_session_without_an_overlay_backs_a_network_and_its_room_directory() {
        RecordingCommunitySession community = new RecordingCommunitySession(
                RecordingCommunitySession.createPresence(SELF_KEY, "Rowan", "demo", "1.0.0", true, PlayerStatus.AVAILABLE)
        );
        BeaconLinkSession session = new RecordingBeaconLink(community, List.of(), null, null).open();
        LinkNetwork network = new LinkNetwork(session);
        LinkRoomDirectory directory = new LinkRoomDirectory(network);

        Assertions.assertEquals(session.getParticipant(), network.getLocalAddress());
        Assertions.assertTrue(directory.search().getRooms().isEmpty());
        Assertions.assertThrows(UnsupportedOperationException.class, () -> network.openPort(0), "a port is the overlay's");

        directory.close();
        network.close();
    }
}
