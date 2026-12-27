package org.fogofwarlabs.sc4j.net.discovery;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.test.ManualNetworkClock;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.fogofwarlabs.sc4j.net.udp.UdpDatagramEndpoint;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Tests {@link LanRoomDirectory} on in-memory local networks with a manual clock: a search queries its targets until its answer time passed and
 * finds the published rooms with the addresses of their hosts, the rooms of another mod version apart with their refusal, the latest
 * published description and the privacy of a room with a password; a withdrawn room is not found, a join is the host's address, a
 * description longer than a discovery datagram is refused, the broadcast targets start with the loopback address, and the answers of one port
 * at two addresses of this machine come from one host.
 */
final class LanRoomDirectoryTest {
    private static final int DIGEST_LENGTH = 32;
    private static final @NotNull String ENGINE_VERSION = "0.1";
    private static final @NotNull String MOD_ID = "duel";

    private static final int CAPACITY = 4;
    private static final byte @NotNull [] MOD_DATA = {12};

    private static final long ROUND_MILLIS = 10L;

    private static final @NotNull String OTHER_LOOPBACK = "127.0.0.2";
    private static final @NotNull String OTHER_MACHINE = "192.0.2.1";

    private static @NotNull SessionIdentity createIdentity(@NotNull String version) {
        byte[] digest = new byte[DIGEST_LENGTH];

        return SessionIdentity.of(ENGINE_VERSION, MOD_ID, SemanticVersion.parse(version), digest, digest);
    }


    private final @NotNull InMemoryDatagramNetwork memory;
    private final @NotNull ManualNetworkClock clock;

    private final @NotNull List<@NotNull LanNetwork> networks;
    private final @NotNull List<@NotNull LanRoomDirectory> directories;

    LanRoomDirectoryTest() {
        this.memory = new InMemoryDatagramNetwork();
        this.clock  = new ManualNetworkClock();

        this.networks    = new ArrayList<>();
        this.directories = new ArrayList<>();
    }

    @AfterEach
    void close() {
        for (LanRoomDirectory directory : this.directories) {
            directory.close();
        }

        for (LanNetwork network : this.networks) {
            network.close();
        }
    }

    @Test
    void a_search_finds_the_published_rooms_with_their_hosts_and_the_other_versions_apart() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0");
        LanRoomDirectory host = this.open(identity, List.of());
        LanRoomDirectory otherHost = this.open(createIdentity("1.1.0"), List.of());
        LanRoomDirectory client = this.open(identity, List.of(this.networks.get(0).getLocalAddress(), this.networks.get(1).getLocalAddress()));
        PublishedRoom published = host.publish(new RoomDescription("Duel at noon", "host", "Crossing", 1, CAPACITY, false, false, MOD_DATA), "");

        otherHost.publish(new RoomDescription("Newer duel", "Crossing", 1, CAPACITY), "secret");

        RoomSearch<InetSocketAddress> search = client.search();

        this.pollUntilComplete(search);

        Assertions.assertFalse(search.isFailed());
        Assertions.assertEquals(1, search.getRooms().size());
        Assertions.assertEquals(1, search.getOtherRooms().size());

        FoundRoom<InetSocketAddress> found = search.getRooms().getFirst();
        FoundRoom<InetSocketAddress> other = search.getOtherRooms().getFirst();

        Assertions.assertEquals(this.networks.get(0).getLocalAddress(), found.getHost());
        Assertions.assertEquals(published.getDescription(), found.getDescription());
        Assertions.assertEquals(identity, found.getIdentity());
        Assertions.assertTrue(found.isJoinable());
        Assertions.assertFalse(found.isPrivate());
        Assertions.assertArrayEquals(MOD_DATA, found.getDescription().getModData());
        Assertions.assertEquals(JoinRefusal.MOD_VERSION, other.getJoinRefusal());
        Assertions.assertTrue(other.isPrivate(), "a room with a password is private");
        Assertions.assertFalse(other.isJoinable());

        RoomJoin<InetSocketAddress> join = client.join(found, "ignored");

        Assertions.assertEquals(found.getHost(), join.getHost());
        Assertions.assertEquals("", join.getPassword(), "a public room takes no password");
        Assertions.assertNull(join.getRefusal());
        Assertions.assertThrows(IllegalArgumentException.class, () -> host.join(found, ""), "a host does not join its own room");

        published.update(new RoomDescription("Duel at noon", "host", "Crossing", 2, CAPACITY, true, false, MOD_DATA));

        RoomSearch<InetSocketAddress> again = client.search();

        this.pollUntilComplete(again);

        Assertions.assertEquals(2, again.getRooms().getFirst().getDescription().getMemberCount());
        Assertions.assertFalse(again.getRooms().getFirst().isJoinable(), "a started room is closed");

        published.withdraw();

        RoomSearch<InetSocketAddress> withdrawn = client.search();

        this.pollUntilComplete(withdrawn);

        Assertions.assertEquals(List.of(), withdrawn.getRooms());
        Assertions.assertThrows(IllegalStateException.class, () -> published.update(new RoomDescription("Duel", "Crossing", 1, CAPACITY)));
    }

    @Test
    void the_broadcast_targets_start_with_the_loopback_address_at_the_port() {
        List<InetSocketAddress> targets = LanRoomDirectory.findBroadcastTargets(LanNetwork.DEFAULT_PORT);

        Assertions.assertEquals(new InetSocketAddress(LanRoomDirectory.LOOPBACK, LanNetwork.DEFAULT_PORT), targets.getFirst());

        for (InetSocketAddress target : targets) {
            Assertions.assertEquals(LanNetwork.DEFAULT_PORT, target.getPort());
        }
    }

    @Test
    void is_same_host_should_match_one_port_at_two_addresses_of_this_machine_only() throws SocketException {
        InetSocketAddress loopback = new InetSocketAddress(LanRoomDirectory.LOOPBACK, LanNetwork.DEFAULT_PORT);

        Assertions.assertTrue(LanRoomDirectory.isSameHost(loopback, new InetSocketAddress(LanRoomDirectory.LOOPBACK, LanNetwork.DEFAULT_PORT)));
        Assertions.assertTrue(LanRoomDirectory.isSameHost(loopback, new InetSocketAddress(OTHER_LOOPBACK, LanNetwork.DEFAULT_PORT)));
        Assertions.assertFalse(LanRoomDirectory.isSameHost(loopback, new InetSocketAddress(LanRoomDirectory.LOOPBACK, LanNetwork.DEFAULT_PORT + 1)),
                               "another port of this machine is another host");
        Assertions.assertFalse(LanRoomDirectory.isSameHost(loopback, new InetSocketAddress(OTHER_MACHINE, LanNetwork.DEFAULT_PORT)),
                               "another machine is another host");

        for (NetworkInterface networkInterface : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            for (InetAddress address : Collections.list(networkInterface.getInetAddresses())) {
                Assertions.assertTrue(LanRoomDirectory.isSameHost(loopback, new InetSocketAddress(address, LanNetwork.DEFAULT_PORT)),
                                      "an interface address of this machine is the loopback address's host");
            }
        }
    }

    @Test
    void a_directory_publishes_one_room_at_a_time_and_does_nothing_after_its_close() throws IOException {
        LanRoomDirectory host = this.open(createIdentity("1.0.0"), List.of());
        PublishedRoom first = host.publish(new RoomDescription("First", "Crossing", 1, CAPACITY), "");

        Assertions.assertThrows(IllegalStateException.class, () -> host.publish(new RoomDescription("Second", "Crossing", 1, CAPACITY), ""));

        first.withdraw();
        host.publish(new RoomDescription("Second", "Crossing", 1, CAPACITY), "");
        host.close();
        host.poll();

        Assertions.assertThrows(IllegalStateException.class, host::search);
    }

    @Test
    void publish_should_reject_a_description_longer_than_a_discovery_datagram() throws IOException {
        LanRoomDirectory host = this.open(createIdentity("1.0.0"), List.of());
        String longName = "x".repeat(UdpDatagramEndpoint.DEFAULT_MAXIMUM_DATAGRAM_LENGTH);

        Assertions.assertThrows(IllegalArgumentException.class, () -> host.publish(new RoomDescription(longName, "Crossing", 1, CAPACITY), ""));

        PublishedRoom published = host.publish(new RoomDescription("Duel", "Crossing", 1, CAPACITY), "");

        Assertions.assertFalse(published.isWithdrawn(), "a refused description leaves the directory free to publish");
    }

    @Test
    void update_should_reject_a_description_longer_than_a_discovery_datagram_and_keep_the_listed_one() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0");
        LanRoomDirectory host = this.open(identity, List.of());
        LanRoomDirectory client = this.open(identity, List.of(this.networks.get(0).getLocalAddress()));
        PublishedRoom published = host.publish(new RoomDescription("Duel", "Crossing", 1, CAPACITY), "");
        RoomDescription listed = published.getDescription();
        String longMapName = "x".repeat(UdpDatagramEndpoint.DEFAULT_MAXIMUM_DATAGRAM_LENGTH);

        Assertions.assertThrows(IllegalArgumentException.class, () -> published.update(new RoomDescription("Duel", longMapName, 1, CAPACITY)));
        Assertions.assertEquals(listed, published.getDescription());

        RoomSearch<InetSocketAddress> search = client.search();

        this.pollUntilComplete(search);

        Assertions.assertEquals(List.of(listed), search.getRooms().stream().map(FoundRoom::getDescription).toList());
    }

    private @NotNull LanRoomDirectory open(@NotNull SessionIdentity identity, @NotNull List<@NotNull InetSocketAddress> targets) throws IOException {
        LanNetwork network = new LanNetwork(this.memory.open());
        LanRoomDirectory directory = new LanRoomDirectory(network, this.clock, identity, targets);

        this.networks.add(network);
        this.directories.add(directory);

        return directory;
    }

    private void pollUntilComplete(@NotNull RoomSearch<InetSocketAddress> search) throws IOException {
        while (!search.isComplete()) {
            for (LanRoomDirectory directory : this.directories) {
                directory.poll();
            }

            this.clock.advance(ROUND_MILLIS);
        }
    }
}
