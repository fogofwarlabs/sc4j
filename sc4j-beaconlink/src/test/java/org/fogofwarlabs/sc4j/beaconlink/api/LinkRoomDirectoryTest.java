package org.fogofwarlabs.sc4j.beaconlink.api;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient;
import org.fogofwarlabs.sc4j.beaconlink.peer.PeerSocket;
import org.fogofwarlabs.sc4j.beaconlink.test.client.ClientScenario;
import org.fogofwarlabs.sc4j.beaconlink.test.nat.NatType;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests that the Beacon.Link room directory's poll closes the channel of an admitted guest the overlay cannot take and reports the failure to
 * the admission without throwing.
 */
final class LinkRoomDirectoryTest {
    private static final @NotNull SessionIdentity IDENTITY = ClientScenario.createIdentity("1.0.0");
    private static final @NotNull RoomDescription ROOM = new RoomDescription("Evening game", "Ford", 1, 4);
    private static final long CHANNEL_STEP_MILLIS = 100L;
    private static final long CONNECT_MILLIS = 30_000L;

    /**
     * Admits every guest after closing the host's overlay, which then cannot take the guest, and records the failures.
     */
    private static final class ClosingAdmission implements LinkAdmission {
        private final @NotNull BeaconLinkClient host;
        private final @NotNull List<@NotNull LinkParticipant> admitted;
        private final @NotNull List<@NotNull RuntimeException> failures;

        private ClosingAdmission(@NotNull BeaconLinkClient host) {
            this.host     = host;
            this.admitted = new ArrayList<>();
            this.failures = new ArrayList<>();
        }

        @Override
        public @Nullable JoinRefusal findRefusal(@NotNull HostedRoom room, @NotNull ParticipantChannel channel) {
            this.admitted.add(channel.getPeer());
            this.host.getOverlay().close();

            return null;
        }

        @Override
        public void onAdmissionFailed(@NotNull HostedRoom room, @NotNull ParticipantChannel channel, @NotNull RuntimeException failure) {
            this.failures.add(failure);
        }
    }


    private final @NotNull ClientScenario scenario;

    LinkRoomDirectoryTest() {
        this.scenario = new ClientScenario();
    }

    @AfterEach
    void closeScenario() {
        this.scenario.close();
    }

    private @NotNull BeaconLinkClient openClient(@NotNull PeerSocket node, @NotNull NatType type) throws IOException {
        BeaconLinkClient client = this.scenario.openClient(ParticipantIdentity.of(IDENTITY), List.of(ClientScenario.listed(node)),
                                                           this.scenario.openNat(type).openEndpoint());

        this.scenario.await(() -> client.findObservedAddress() != null, "the client registers");

        return client;
    }

    @Test
    void poll_should_close_the_channel_of_an_admitted_joiner_the_overlay_cannot_take_and_report_the_failure() throws IOException {
        PeerSocket node = this.scenario.openNode(ClientScenario.createNodeConfiguration());
        BeaconLinkClient host = this.openClient(node, NatType.FULL_CONE);
        BeaconLinkClient joiner = this.openClient(node, NatType.PORT_RESTRICTED);
        ClosingAdmission admission = new ClosingAdmission(host);
        LinkRoomDirectory hostDirectory = new LinkRoomDirectory(new LinkNetwork(host), admission);
        HostedRoom published = hostDirectory.publish(ROOM, "");

        this.scenario.await(() -> published.getState() == HostedRoomState.PUBLISHED, "the room is published");
        this.scenario.addPollAction(hostDirectory::poll);

        LinkRoomSearch search = host.searchRooms();

        this.scenario.await(search::isComplete, "the search completes");

        FoundRoom<LinkParticipant> found = search.getRooms().getFirst();
        LinkRoomJoin join = new LinkRoomDirectory(new LinkNetwork(joiner)).join(found, "");

        this.scenario.advanceUntil(() -> join.getState() == ChannelState.CLOSED, CONNECT_MILLIS, CHANNEL_STEP_MILLIS,
                                   "the host closes the channel the overlay did not take");

        Assertions.assertEquals(List.of(joiner.getParticipant()), admission.admitted);
        Assertions.assertEquals(1, admission.failures.size());
        Assertions.assertInstanceOf(IllegalStateException.class, admission.failures.getFirst());
        Assertions.assertEquals(ChannelFailure.CLOSED_BY_PEER, join.findFailure());

        hostDirectory.close();
    }
}
