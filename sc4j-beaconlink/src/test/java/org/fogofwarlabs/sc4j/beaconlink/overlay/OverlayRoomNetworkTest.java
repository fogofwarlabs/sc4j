package org.fogofwarlabs.sc4j.beaconlink.overlay;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.*;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.PeerReachability;
import org.fogofwarlabs.sc4j.net.Reachability;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.RoomConnection;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.fogofwarlabs.sc4j.net.discovery.RoomNetworkState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Tests two {@link LinkRoomNetwork}s over one node on 127.0.0.1: the guest finds the room of the host and plays on the port of its connection, and
 * closing the connections ends the channel and the ports but not the sessions, so that the next room uses the same ports.
 */
final class OverlayRoomNetworkTest {
    private static final @NotNull ParticipantIdentity IDENTITY = ClientScenario.createParticipant("1.0.0");
    private static final int CAPACITY = 2;

    private static final long STEP_MILLIS = 100L;
    private static final long WAIT_MILLIS = 60_000L;
    /**
     * The time in which a published room reaches the node, before the guest searches again.
     */
    private static final long PUBLISH_MILLIS = 2_000L;
    private static final int SENT_VALUE = 42;

    /**
     * Opens the sessions of one machine at a node of the scenario.
     */
    private final class ScenarioBeaconLink implements BeaconLink {
        private final @NotNull PeerSocket node;

        private ScenarioBeaconLink(@NotNull PeerSocket node) {
            this.node = node;
        }

        @Override
        public @Nullable LinkAccount findAccount() {
            return null;
        }

        @Override
        public @NotNull BeaconLinkSession open() throws IOException {
            return OverlayRoomNetworkTest.this.scenario.openClient(IDENTITY, List.of(ClientScenario.listed(this.node)));
        }
    }

    private static @Nullable FoundRoom<LinkParticipant> findRoom(@NotNull LinkRoomNetwork network, @NotNull String name) {
        for (FoundRoom<LinkParticipant> room : network.getRooms()) {
            if (room.getDescription().getRoomName().equals(name)) {
                return room;
            }
        }

        return null;
    }

    private static boolean receiveFrom(@NotNull DatagramLink<LinkParticipant> port, @NotNull ByteBuffer buffer, @NotNull LinkParticipant sender) {
        try {
            return sender.equals(port.receive(buffer.clear()));
        } catch (IOException exception) {
            throw Exceptions.newUncheckedIOException(exception);
        }
    }


    private final @NotNull ClientScenario scenario;

    OverlayRoomNetworkTest() {
        this.scenario = new ClientScenario();
    }

    @AfterEach
    void closeScenario() {
        this.scenario.close();
    }

    @Test
    void the_sessions_go_on_from_one_room_to_the_next() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());

        try (LinkRoomNetwork host = new LinkRoomNetwork(new ScenarioBeaconLink(node));
             LinkRoomNetwork guest = new LinkRoomNetwork(new ScenarioBeaconLink(node))) {
            BeaconLinkSession hostSession = Objects.requireNonNull(host.findSession());
            BeaconLinkSession guestSession = Objects.requireNonNull(guest.findSession());

            this.scenario.addPollAction(host::update);
            this.scenario.addPollAction(guest::update);
            this.await(() -> host.getState() == RoomNetworkState.READY && guest.getState() == RoomNetworkState.READY, "a node registers both sessions");

            this.playRoom(host, guest, "First duel");

            Assertions.assertNull(hostSession.getOverlay().findChannel(guestSession.getParticipant()), "the host's room closed the channel");
            Assertions.assertNull(guestSession.getOverlay().findChannel(hostSession.getParticipant()), "the guest's room closed the channel");
            Assertions.assertFalse(hostSession.isClosed());
            Assertions.assertFalse(guestSession.isClosed());

            this.playRoom(host, guest, "Second duel");

            Assertions.assertSame(hostSession, host.findSession());
            Assertions.assertSame(guestSession, guest.findSession());
        }
    }

    private void await(@NotNull BooleanSupplier condition, @NotNull String description) throws IOException {
        this.scenario.advanceUntil(condition, WAIT_MILLIS, STEP_MILLIS, description);
    }

    /**
     * Hosts a room, finds and joins it, sends a datagram from the host to the guest and closes both connections.
     */
    private void playRoom(@NotNull LinkRoomNetwork host, @NotNull LinkRoomNetwork guest, @NotNull String name) throws IOException {
        try (RoomConnection<LinkParticipant> hosting = host.openHost()) {
            ClientScenario.PollAction poll = hosting.getDirectory()::poll;

            this.scenario.addPollAction(poll);
            hosting.getDirectory().publish(new RoomDescription(name, "Crossing", 1, CAPACITY), "");
            this.scenario.advance(PUBLISH_MILLIS);
            guest.refresh();
            this.await(() -> findRoom(guest, name) != null, "the guest finds the room");

            FoundRoom<LinkParticipant> found = Objects.requireNonNull(findRoom(guest, name));
            LinkParticipant hostParticipant = hosting.getNetwork().getLocalAddress();

            Assertions.assertEquals(hostParticipant, found.getHost());

            try (RoomConnection<LinkParticipant> joining = guest.openGuest(found.getHost())) {
                PeerReachability<LinkParticipant> hostReachability = hosting.getNetwork().getReachability();
                PeerReachability<LinkParticipant> guestReachability = joining.getNetwork().getReachability();
                LinkParticipant guestParticipant = joining.getNetwork().getLocalAddress();

                joining.getDirectory().join(found, "");
                this.await(() -> hostReachability.getReachability(guestParticipant) == Reachability.REACHABLE &&
                                 guestReachability.getReachability(hostParticipant) == Reachability.REACHABLE, "the machines reach each other");

                DatagramLink<LinkParticipant> hostPort = hosting.getNetwork().openPort(GameNetwork.GAME_PORT);
                DatagramLink<LinkParticipant> guestPort = joining.getNetwork().openPort(GameNetwork.GAME_PORT);
                ByteBuffer buffer = ByteBuffer.allocate(Integer.BYTES);

                hostPort.send(ByteBuffer.allocate(Integer.BYTES).putInt(0, SENT_VALUE), guestParticipant);
                this.await(() -> receiveFrom(guestPort, buffer, hostParticipant), "the datagram arrives");

                Assertions.assertEquals(SENT_VALUE, buffer.getInt(0));
            }

            this.scenario.removePollAction(poll);
        }
    }
}
