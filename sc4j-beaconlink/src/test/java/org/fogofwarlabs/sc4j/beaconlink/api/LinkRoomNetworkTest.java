package org.fogofwarlabs.sc4j.beaconlink.api;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.community.PlayerStatus;
import org.fogofwarlabs.sc4j.beaconlink.api.community.RecordingBeaconLink;
import org.fogofwarlabs.sc4j.beaconlink.api.community.RecordingCommunitySession;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.LatencyEstimate;
import org.fogofwarlabs.sc4j.net.discovery.*;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Tests the state of a {@link LinkRoomNetwork} and the life of its one session: it is ready while a node is registered, its open rooms keep the
 * session after it closed and the last of them closes it, and a session that cannot be opened or whose socket fails is a state with a reason
 * that a refresh leaves.
 */
final class LinkRoomNetworkTest {
    private static final @NotNull InetSocketAddress OBSERVED_ADDRESS = new InetSocketAddress(InetAddress.ofLiteral("203.0.113.7"), 40000);
    private static final @NotNull String NO_SOCKET = "no socket";
    private static final int SELF_KEY = 7;
    private static final int HOST_KEY = 8;
    private static final int CAPACITY = 4;

    /**
     * Opens recorded sessions and keeps them, or fails to.
     */
    private static final class TestBeaconLink implements BeaconLink {
        private final @NotNull RecordingBeaconLink recorded;
        private final @NotNull List<@NotNull BeaconLinkSession> sessions;

        private boolean refusing;

        private TestBeaconLink(@NotNull RecordingBeaconLink recorded) {
            this.recorded = recorded;
            this.sessions = new ArrayList<>();

            this.refusing = false;
        }

        @Override
        public @Nullable LinkAccount findAccount() {
            return this.recorded.findAccount();
        }

        @Override
        public @NotNull BeaconLinkSession open() throws IOException {
            if (this.refusing) {
                throw Exceptions.newIOException(NO_SOCKET);
            }

            BeaconLinkSession session = this.recorded.open();

            this.sessions.add(session);

            return session;
        }
    }

    private static @NotNull FoundRoom<LinkParticipant> createRoom(@NotNull String name, @Nullable JoinRefusal refusal) {
        byte[] key = new byte[LinkPlayer.KEY_LENGTH];

        key[0] = HOST_KEY;

        return new FoundRoom<>(LinkParticipant.of(LinkPlayer.of(key), 1L), 1L, new RoomDescription(name, "Crossing", 1, CAPACITY), refusal,
                               LatencyEstimate.UNKNOWN);
    }

    private static @NotNull RecordingBeaconLink createRecorded(@NotNull List<@NotNull FoundRoom<LinkParticipant>> rooms) {
        RecordingCommunitySession community = new RecordingCommunitySession(
                RecordingCommunitySession.createPresence(SELF_KEY, "Rowan", "example", "1.0.0", true, PlayerStatus.AVAILABLE)
        );

        return new RecordingBeaconLink(community, rooms, null, null);
    }

    @Test
    void the_network_is_ready_and_lists_the_rooms_while_a_node_is_registered() {
        FoundRoom<LinkParticipant> room = createRoom("Duel", null);
        FoundRoom<LinkParticipant> otherRoom = createRoom("Newer duel", JoinRefusal.MOD_VERSION);
        RecordingBeaconLink recorded = createRecorded(List.of(otherRoom, room));

        try (LinkRoomNetwork network = new LinkRoomNetwork(recorded)) {
            Assertions.assertEquals(RoomNetworkState.CONNECTING, network.getState());
            Assertions.assertFalse(network.update());
            Assertions.assertThrows(IllegalStateException.class, network::openHost);

            network.refresh();
            recorded.setObservedAddress(OBSERVED_ADDRESS);

            Assertions.assertEquals(RoomNetworkState.READY, network.getState());
            Assertions.assertFalse(network.update(), "the update starts the first search");
            Assertions.assertTrue(network.update());
            Assertions.assertEquals(List.of(room, otherRoom), network.getRooms());
            Assertions.assertFalse(network.isSearchFailed());

            recorded.setObservedAddress(null);
            recorded.setFailure(LinkFailure.TOO_MANY_CONNECTIONS);

            Assertions.assertEquals(RoomNetworkState.CONNECTING, network.getState());
            Assertions.assertEquals(LinkFailure.TOO_MANY_CONNECTIONS.get(Locale.ENGLISH), network.describeFailure(Locale.ENGLISH));
        }
    }

    @Test
    void the_last_open_room_of_a_closed_network_closes_the_session() {
        RecordingBeaconLink recorded = createRecorded(List.of());

        recorded.setObservedAddress(OBSERVED_ADDRESS);

        LinkRoomNetwork network = new LinkRoomNetwork(recorded);
        BeaconLinkSession session = Objects.requireNonNull(network.findSession());
        RoomConnection<LinkParticipant> first = network.openHost();
        RoomConnection<LinkParticipant> second = network.openGuest(createRoom("Duel", null).getHost());

        network.close();
        network.close();

        Assertions.assertEquals(RoomNetworkState.CLOSED, network.getState());
        Assertions.assertSame(session, network.findSession());
        Assertions.assertThrows(IllegalStateException.class, network::openHost);

        first.close();
        first.close();

        Assertions.assertFalse(session.isClosed(), "closing one room twice keeps the session of the other");
        Assertions.assertThrows(IllegalStateException.class, () -> first.getNetwork().openPort(GameNetwork.GAME_PORT));

        second.close();

        Assertions.assertTrue(session.isClosed());
        Assertions.assertNull(network.findSession());
    }

    @Test
    void a_room_that_closes_leaves_the_session_of_the_open_network() {
        RecordingBeaconLink recorded = createRecorded(List.of());

        recorded.setObservedAddress(OBSERVED_ADDRESS);

        LinkRoomNetwork network = new LinkRoomNetwork(recorded);
        BeaconLinkSession session = Objects.requireNonNull(network.findSession());

        network.openHost().close();

        Assertions.assertFalse(session.isClosed());
        Assertions.assertEquals(RoomNetworkState.READY, network.getState());

        network.close();

        Assertions.assertTrue(session.isClosed());
    }

    @Test
    void a_session_that_cannot_be_opened_fails_the_network_until_a_refresh() {
        TestBeaconLink beaconLink = new TestBeaconLink(createRecorded(List.of()));

        beaconLink.refusing = true;

        try (LinkRoomNetwork network = new LinkRoomNetwork(beaconLink)) {
            Assertions.assertEquals(RoomNetworkState.FAILED, network.getState());
            Assertions.assertEquals(NO_SOCKET, network.describeFailure(Locale.ENGLISH));
            Assertions.assertFalse(network.update());
            Assertions.assertNull(network.findSession());

            beaconLink.refusing = false;
            network.refresh();

            Assertions.assertEquals(RoomNetworkState.CONNECTING, network.getState());
            Assertions.assertNull(network.describeFailure(Locale.ENGLISH));
            Assertions.assertEquals(beaconLink.sessions, List.of(Objects.requireNonNull(network.findSession())));
        }
    }

    @Test
    void a_session_whose_account_signed_out_fails_the_network_until_a_refresh() {
        RecordingBeaconLink recorded = createRecorded(List.of());
        TestBeaconLink beaconLink = new TestBeaconLink(recorded);

        try (LinkRoomNetwork network = new LinkRoomNetwork(beaconLink)) {
            recorded.setFailure(LinkFailure.TOO_MANY_CONNECTIONS);
            Assertions.assertEquals(RoomNetworkState.CONNECTING, network.getState(), "the nodes are tried again");

            recorded.setFailure(LinkFailure.SIGNED_OUT);
            Assertions.assertEquals(RoomNetworkState.FAILED, network.getState());

            network.refresh();
            recorded.setFailure(null);

            Assertions.assertEquals(2, beaconLink.sessions.size());
            Assertions.assertTrue(beaconLink.sessions.getFirst().isClosed());
            Assertions.assertEquals(RoomNetworkState.CONNECTING, network.getState());
        }
    }

    @Test
    void a_session_whose_socket_fails_is_closed_and_a_refresh_opens_another() {
        RecordingBeaconLink recorded = createRecorded(List.of());
        TestBeaconLink beaconLink = new TestBeaconLink(recorded);

        recorded.setObservedAddress(OBSERVED_ADDRESS);

        LinkRoomNetwork network = new LinkRoomNetwork(beaconLink);
        RoomConnection<LinkParticipant> orphan = network.openHost();

        recorded.setSocketFailure(Exceptions.newIOException(NO_SOCKET));

        Assertions.assertFalse(network.update());
        Assertions.assertEquals(RoomNetworkState.FAILED, network.getState());
        Assertions.assertEquals(NO_SOCKET, network.describeFailure(Locale.ENGLISH));
        Assertions.assertTrue(beaconLink.sessions.getFirst().isClosed());

        recorded.setSocketFailure(null);
        network.refresh();

        RoomConnection<LinkParticipant> room = network.openHost();

        orphan.close();
        network.close();

        Assertions.assertFalse(beaconLink.sessions.getLast().isClosed(), "a room of the failed session does not count for the new one");

        room.close();

        Assertions.assertEquals(2, beaconLink.sessions.size());
        Assertions.assertTrue(beaconLink.sessions.getLast().isClosed());
    }
}
