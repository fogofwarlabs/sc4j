package org.fogofwarlabs.sc4j.net.discovery;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * Tests {@link LanRoomNetwork} on 127.0.0.1: a guest finds, joins and loses the room of a host, a hosted room goes on after its room network
 * closed, only one program hosts at the port, and a room list that cannot be opened fails the network.
 */
final class LanRoomNetworkTest {
    private static final int DIGEST_LENGTH = 32;
    private static final int CAPACITY = 4;
    private static final @NotNull RoomDescription ROOM = new RoomDescription("Duel at noon", "Crossing", 1, CAPACITY);

    private static final long WAIT_NANOS = 20_000_000_000L;
    /**
     * An address of the documentation network 192.0.2.0/24, which no machine has.
     */
    private static final @NotNull String FOREIGN_IP = "192.0.2.1";

    private static @NotNull SessionIdentity createIdentity(@NotNull String version) {
        return SessionIdentity.of("0.1", "duel", SemanticVersion.parse(version), new byte[DIGEST_LENGTH], new byte[DIGEST_LENGTH]);
    }

    private static @NotNull NetworkAddress findFreeAddress() throws IOException {
        try (LanNetwork network = LanNetwork.open(NetworkAddress.ofLoopback(NetworkAddress.ANY_PORT))) {
            return network.getLocalAddress();
        }
    }


    private final @NotNull NetworkAddress hostAddress;
    private final @NotNull List<@NotNull LanRoomNetwork> networks;
    private final @NotNull List<@NotNull RoomConnection<NetworkAddress>> connections;

    LanRoomNetworkTest() throws IOException {
        this.hostAddress = findFreeAddress();
        this.networks    = new ArrayList<>();
        this.connections = new ArrayList<>();
    }

    @AfterEach
    void close() {
        for (RoomConnection<NetworkAddress> connection : this.connections) {
            connection.close();
        }

        for (LanRoomNetwork network : this.networks) {
            network.close();
        }
    }

    @Test
    void a_guest_should_find_and_join_the_room_of_a_host_until_the_host_withdraws_it() throws IOException {
        LanRoomNetwork host = this.open("1.0.0", this.hostAddress);
        LanRoomNetwork guest = this.open("1.0.0", this.hostAddress);
        LanRoomNetwork otherGuest = this.open("2.0.0", this.hostAddress);

        Assertions.assertEquals(RoomNetworkState.READY, guest.getState());
        Assertions.assertNull(guest.describeFailure(Locale.ENGLISH));

        PublishedRoom published = this.openHost(host).getDirectory().publish(ROOM, "");

        this.pollUntil(() -> !guest.getRooms().isEmpty() && !otherGuest.getRooms().isEmpty());

        FoundRoom<NetworkAddress> found = guest.getRooms().getFirst();

        Assertions.assertEquals(1, guest.getRooms().size());
        Assertions.assertEquals(published.getDescription(), found.getDescription());
        Assertions.assertEquals(this.hostAddress, found.getHost());
        Assertions.assertTrue(found.isJoinable());
        Assertions.assertFalse(guest.isSearchFailed());
        Assertions.assertFalse(otherGuest.getRooms().getFirst().isJoinable(), "a room of another mod version is listed but not joinable");

        RoomConnection<NetworkAddress> joining = guest.openGuest(found.getHost());

        this.connections.add(joining);

        Assertions.assertNotEquals(this.hostAddress, joining.getNetwork().getLocalAddress(), "a guest binds a port of its own");
        Assertions.assertEquals(this.hostAddress, joining.getDirectory().join(found, "").getHost());

        published.withdraw();
        this.pollUntil(() -> guest.getRooms().isEmpty());
    }

    @Test
    void a_hosted_room_should_go_on_after_its_room_network_closed() throws IOException {
        LanRoomNetwork host = this.open("1.0.0", this.hostAddress);
        LanRoomNetwork guest = this.open("1.0.0", this.hostAddress);

        this.openHost(host).getDirectory().publish(ROOM, "");
        host.close();
        host.close();
        host.refresh();

        Assertions.assertEquals(RoomNetworkState.CLOSED, host.getState());
        Assertions.assertFalse(host.update());
        Assertions.assertEquals(List.of(), host.getRooms());
        Assertions.assertThrows(IllegalStateException.class, host::openHost);
        Assertions.assertThrows(IllegalStateException.class, () -> host.openGuest(this.hostAddress));

        this.pollUntil(() -> !guest.getRooms().isEmpty());
    }

    @Test
    void open_host_should_fail_while_another_room_uses_the_port() throws IOException {
        LanRoomNetwork first = this.open("1.0.0", this.hostAddress);
        LanRoomNetwork second = this.open("1.0.0", this.hostAddress);
        RoomConnection<NetworkAddress> hosting = this.openHost(first);

        Assertions.assertThrows(IOException.class, second::openHost);
        Assertions.assertEquals(RoomNetworkState.READY, second.getState(), "the room list goes on");

        hosting.close();
        hosting.close();

        this.openHost(second);
    }

    @Test
    void a_room_list_that_cannot_be_opened_should_fail_the_network() {
        LanRoomNetwork network = this.open("1.0.0", NetworkAddress.parse(FOREIGN_IP, LanNetwork.DEFAULT_PORT));

        Assertions.assertEquals(RoomNetworkState.FAILED, network.getState());
        Assertions.assertNotNull(network.describeFailure(Locale.ENGLISH));
        Assertions.assertFalse(network.update());

        network.refresh();

        Assertions.assertEquals(RoomNetworkState.FAILED, network.getState());
        Assertions.assertThrows(IOException.class, network::openHost);

        network.close();

        Assertions.assertEquals(RoomNetworkState.CLOSED, network.getState());
    }

    private @NotNull LanRoomNetwork open(@NotNull String version, @NotNull NetworkAddress address) {
        LanRoomNetwork network = new LanRoomNetwork(createIdentity(version), address);

        this.networks.add(network);

        return network;
    }

    private @NotNull RoomConnection<NetworkAddress> openHost(@NotNull LanRoomNetwork network) throws IOException {
        RoomConnection<NetworkAddress> connection = network.openHost();

        this.connections.add(connection);

        return connection;
    }

    /**
     * Updates every room network and polls every open room until the condition holds.
     */
    private void pollUntil(@NotNull BooleanSupplier condition) throws IOException {
        long deadline = System.nanoTime() + WAIT_NANOS;

        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            for (RoomConnection<NetworkAddress> connection : this.connections) {
                connection.getDirectory().poll();
            }

            for (LanRoomNetwork network : this.networks) {
                network.update();
            }

            Thread.onSpinWait();
        }

        Assertions.assertTrue(condition.getAsBoolean(), "the room networks did not get there in time");
    }
}
