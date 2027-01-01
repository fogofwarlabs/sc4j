package org.fogofwarlabs.sc4j.net.discovery;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.net.DatagramLink;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.LinkConditions;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.test.ManualNetworkClock;
import org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.fogofwarlabs.sc4j.net.udp.UdpDatagramEndpoint;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests {@link LanRoomDirectory} on in-memory local networks with a manual clock: a search queries its targets until its answer time passed and
 * finds the published rooms with the addresses of their hosts, the rooms of another mod version apart with their refusal, the latest
 * published description and the privacy of a room with a password; a room of a machine with two addresses is found once, a withdrawn room is not
 * found, not even by an answer that arrives after its farewell, a join is the host's address, a description longer than a discovery datagram is
 * refused, and the broadcast targets start with the loopback address.
 */
final class LanRoomDirectoryTest {
    private static final int DIGEST_LENGTH = 32;
    private static final @NotNull String ENGINE_VERSION = "0.1";
    private static final @NotNull String MOD_ID = "duel";

    private static final int CAPACITY = 4;
    private static final byte @NotNull [] MOD_DATA = {12};

    private static final long SEED = 20261229L;
    private static final long ROUND_MILLIS = 10L;
    private static final long ANSWER_LATENCY_MILLIS = 5L * ROUND_MILLIS;

    /**
     * Joins two endpoints to the link of a machine with two addresses: every datagram leaves from both, and it receives at both.
     */
    private static final class TwoAddressLink implements DatagramLink<NetworkAddress> {
        private final @NotNull DatagramEndpoint first;
        private final @NotNull DatagramEndpoint second;

        private TwoAddressLink(@NotNull DatagramEndpoint first, @NotNull DatagramEndpoint second) {
            this.first  = first;
            this.second = second;
        }

        @Override
        public int getMaximumDatagramLength() {
            return this.first.getMaximumDatagramLength();
        }

        @Override
        public void send(@NotNull ByteBuffer datagram, @NotNull NetworkAddress target) throws IOException {
            this.first.send(datagram.duplicate(), target);
            this.second.send(datagram, target);
        }

        @Override
        public @Nullable NetworkAddress receive(@NotNull ByteBuffer buffer) throws IOException {
            NetworkAddress sender = this.first.receive(buffer);

            return sender != null ? sender : this.second.receive(buffer);
        }

        @Override
        public void close() throws IOException {
            this.first.close();
            this.second.close();
        }
    }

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

        RoomSearch<NetworkAddress> search = client.search();

        this.pollUntilComplete(search);

        Assertions.assertFalse(search.isFailed());
        Assertions.assertEquals(1, search.getRooms().size());
        Assertions.assertEquals(1, search.getOtherRooms().size());

        FoundRoom<NetworkAddress> found = search.getRooms().getFirst();
        FoundRoom<NetworkAddress> other = search.getOtherRooms().getFirst();

        Assertions.assertEquals(this.networks.get(0).getLocalAddress(), found.getHost());
        Assertions.assertEquals(published.getDescription(), found.getDescription());
        Assertions.assertEquals(identity, found.findIdentity());
        Assertions.assertTrue(found.isJoinable());
        Assertions.assertFalse(found.isPrivate());
        Assertions.assertArrayEquals(MOD_DATA, found.getDescription().getModData());
        Assertions.assertEquals(JoinRefusal.MOD_VERSION, other.findJoinRefusal());
        Assertions.assertTrue(other.isPrivate(), "a room with a password is private");
        Assertions.assertFalse(other.isJoinable());

        RoomJoin<NetworkAddress> join = client.join(found, "ignored");

        Assertions.assertEquals(found.getHost(), join.getHost());
        Assertions.assertEquals("", join.getPassword(), "a public room takes no password");
        Assertions.assertNull(join.findRefusal());
        Assertions.assertThrows(IllegalArgumentException.class, () -> host.join(found, ""), "a host does not join its own room");

        published.update(new RoomDescription("Duel at noon", "host", "Crossing", 2, CAPACITY, true, false, MOD_DATA));

        RoomSearch<NetworkAddress> again = client.search();

        this.pollUntilComplete(again);

        Assertions.assertEquals(2, again.getRooms().getFirst().getDescription().getMemberCount());
        Assertions.assertFalse(again.getRooms().getFirst().isJoinable(), "a started room is closed");

        published.withdraw();

        RoomSearch<NetworkAddress> withdrawn = client.search();

        this.pollUntilComplete(withdrawn);

        Assertions.assertEquals(List.of(), withdrawn.getRooms());
        Assertions.assertThrows(IllegalStateException.class, () -> published.update(new RoomDescription("Duel", "Crossing", 1, CAPACITY)));
    }

    @Test
    void a_room_that_answers_from_two_addresses_is_found_once_until_it_is_withdrawn() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0");
        DatagramEndpoint first = this.memory.open();
        DatagramEndpoint second = this.memory.open();
        LanRoomDirectory host = this.open(new LanNetwork(new TwoAddressLink(first, second), first.getLocalAddress()), identity, List.of());
        LanRoomDirectory client = this.open(identity, List.of(second.getLocalAddress(), first.getLocalAddress()));
        PublishedRoom published = host.publish(new RoomDescription("Duel", "Crossing", 1, CAPACITY), "");
        RoomSearch<NetworkAddress> search = client.search();

        this.pollUntilComplete(search);

        FoundRoom<NetworkAddress> found = search.getRooms().getFirst();

        Assertions.assertEquals(1, search.getRooms().size());
        Assertions.assertEquals(first.getLocalAddress(), found.getHost(), "the address that answered first");

        RoomSearch<NetworkAddress> withdrawn = client.search();

        this.pollAll();
        this.pollAll();

        Assertions.assertEquals(1, withdrawn.getRooms().size());

        published.withdraw();
        this.pollAll();

        Assertions.assertTrue(withdrawn.isWithdrawn(found));
        Assertions.assertEquals(List.of(), withdrawn.getRooms());
    }

    @Test
    void an_answer_that_arrives_after_the_farewell_does_not_bring_the_room_back() throws IOException {
        SessionIdentity identity = createIdentity("1.0.0");
        InMemoryDatagramNetwork delayed = new InMemoryDatagramNetwork(this.clock, SEED);
        DatagramEndpoint hostEndpoint = delayed.open();
        DatagramEndpoint clientEndpoint = delayed.open();
        LanRoomDirectory host = this.open(new LanNetwork(hostEndpoint), identity, List.of());
        LanRoomDirectory client = this.open(new LanNetwork(clientEndpoint), identity, List.of(hostEndpoint.getLocalAddress()));
        PublishedRoom published = host.publish(new RoomDescription("Duel", "Crossing", 1, CAPACITY), "");
        RoomSearch<NetworkAddress> search = client.search();

        delayed.setConditions(hostEndpoint, clientEndpoint, new LinkConditions(ANSWER_LATENCY_MILLIS, 0L, 0));
        client.poll();
        host.poll();
        delayed.setConditions(hostEndpoint, clientEndpoint, LinkConditions.NONE);
        published.withdraw();
        this.pollUntilComplete(search);

        Assertions.assertEquals(List.of(), search.getRooms());
    }

    @Test
    void the_broadcast_targets_start_with_the_loopback_address_at_the_port() {
        List<NetworkAddress> targets = LanRoomDirectory.findBroadcastTargets(LanNetwork.DEFAULT_PORT);

        Assertions.assertEquals(NetworkAddress.ofLoopback(LanNetwork.DEFAULT_PORT), targets.getFirst());

        for (NetworkAddress target : targets) {
            Assertions.assertEquals(LanNetwork.DEFAULT_PORT, target.getPort());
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

        RoomSearch<NetworkAddress> search = client.search();

        this.pollUntilComplete(search);

        Assertions.assertEquals(List.of(listed), search.getRooms().stream().map(FoundRoom::getDescription).toList());
    }

    private @NotNull LanRoomDirectory open(@NotNull SessionIdentity identity, @NotNull List<@NotNull NetworkAddress> targets) throws IOException {
        return this.open(new LanNetwork(this.memory.open()), identity, targets);
    }

    private @NotNull LanRoomDirectory open(@NotNull LanNetwork network, @NotNull SessionIdentity identity,
                                           @NotNull List<@NotNull NetworkAddress> targets) {
        LanRoomDirectory directory = new LanRoomDirectory(network, this.clock, identity, targets);

        this.networks.add(network);
        this.directories.add(directory);

        return directory;
    }

    private void pollAll() throws IOException {
        for (LanRoomDirectory directory : this.directories) {
            directory.poll();
        }
    }

    private void pollUntilComplete(@NotNull RoomSearch<NetworkAddress> search) throws IOException {
        while (!search.isComplete()) {
            this.pollAll();
            this.clock.advance(ROUND_MILLIS);
        }
    }
}
