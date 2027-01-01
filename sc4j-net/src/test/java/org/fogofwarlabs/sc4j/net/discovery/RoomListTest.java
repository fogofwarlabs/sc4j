package org.fogofwarlabs.sc4j.net.discovery;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.test.ManualNetworkClock;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Tests the room list: it shows no room until a search completes, then the joinable rooms before the rooms of another mod version, drops a
 * room whose host withdrew it at once, takes a complete search at once and starts the next one only after its search interval.
 */
final class RoomListTest {
    private static final int DIGEST_LENGTH = 32;
    private static final @NotNull String ENGINE_VERSION = "0.1";
    private static final @NotNull String MOD_ID = "duel";

    private static final int CAPACITY = 4;
    private static final @NotNull String HOST = "host";

    private static final long ROUND_MILLIS = 10L;
    private static final int ROUND_LIMIT = 10_000;
    private static final long SEARCH_INTERVAL_MILLIS = 1_000L;

    /**
     * Counts its searches and completes the last one on demand with one room.
     */
    private static final class ManualDirectory implements RoomDirectory<String> {
        private final @NotNull List<@NotNull ManualSearch> searches;

        ManualDirectory() {
            this.searches = new ArrayList<>();
        }

        int getSearchCount() {
            return this.searches.size();
        }

        void completeLastSearch(@NotNull String roomName) {
            this.searches.getLast().complete(new FoundRoom<>(HOST, this.searches.size(), new RoomDescription(roomName, "Crossing", 1, CAPACITY)));
        }


        @Override
        public @NotNull PublishedRoom publish(@NotNull RoomDescription description, @NotNull String password) {
            throw Exceptions.newUnsupportedOperationException("The directory publishes no room");
        }

        @Override
        public @NotNull RoomSearch<String> search() {
            ManualSearch search = new ManualSearch();

            this.searches.add(search);

            return search;
        }

        @Override
        public @NotNull RoomJoin<String> join(@NotNull FoundRoom<String> room, @NotNull String password) {
            throw Exceptions.newUnsupportedOperationException("The directory joins no room");
        }

        @Override
        public void poll() {
        }

        @Override
        public void close() {
        }
    }

    /**
     * Holds one search of a {@link ManualDirectory}, complete once the directory completes it.
     */
    private static final class ManualSearch implements RoomSearch<String> {
        private @NotNull List<@NotNull FoundRoom<String>> rooms;
        private boolean complete;

        ManualSearch() {
            this.rooms    = List.of();
            this.complete = false;
        }

        @Override
        public boolean isComplete() {
            return this.complete;
        }

        @Override
        public boolean isFailed() {
            return false;
        }

        @Override
        public @NotNull List<@NotNull FoundRoom<String>> getRooms() {
            return this.rooms;
        }

        @Override
        public @NotNull List<@NotNull FoundRoom<String>> getOtherRooms() {
            return List.of();
        }


        void complete(@NotNull FoundRoom<String> room) {
            this.rooms    = List.of(room);
            this.complete = true;
        }
    }

    private static @NotNull SessionIdentity createIdentity(@NotNull String version) {
        byte[] digest = new byte[DIGEST_LENGTH];

        return SessionIdentity.of(ENGINE_VERSION, MOD_ID, SemanticVersion.parse(version), digest, digest);
    }

    private static void pollUntilUpdated(@NotNull RoomList<NetworkAddress> list, @NotNull List<@NotNull LanRoomDirectory> directories,
                                         @NotNull ManualNetworkClock clock) throws IOException {
        for (int round = 0; round < ROUND_LIMIT; round++) {
            for (LanRoomDirectory directory : directories) {
                directory.poll();
            }

            clock.advance(ROUND_MILLIS);

            if (list.update()) {
                return;
            }
        }

        Assertions.fail("the search did not complete");
    }

    @Test
    void update_should_list_the_joinable_rooms_first_and_follow_a_withdrawn_room() throws IOException {
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        ManualNetworkClock clock = new ManualNetworkClock();
        SessionIdentity identity = createIdentity("1.0.0");

        try (LanNetwork hostNetwork = new LanNetwork(memory.open());
             LanNetwork otherNetwork = new LanNetwork(memory.open());
             LanNetwork clientNetwork = new LanNetwork(memory.open());
             LanRoomDirectory host = new LanRoomDirectory(hostNetwork, clock, identity, List.of());
             LanRoomDirectory other = new LanRoomDirectory(otherNetwork, clock, createIdentity("1.1.0"), List.of());
             LanRoomDirectory client = new LanRoomDirectory(clientNetwork, clock, identity,
                                                            List.of(otherNetwork.getLocalAddress(), hostNetwork.getLocalAddress()))) {
            List<LanRoomDirectory> directories = List.of(host, other, client);

            other.publish(new RoomDescription("Newer duel", "Crossing", 1, CAPACITY), "");

            PublishedRoom published = host.publish(new RoomDescription("Duel at noon", "Crossing", 1, CAPACITY), "");
            RoomList<NetworkAddress> list = new RoomList<>(client);

            Assertions.assertTrue(list.getRooms().isEmpty(), "no room before a search completes");

            pollUntilUpdated(list, directories, clock);

            Assertions.assertFalse(list.isFailed());
            Assertions.assertEquals(2, list.getRooms().size());
            Assertions.assertEquals("Duel at noon", list.getRooms().get(0).getDescription().getRoomName(), "the joinable room first");
            Assertions.assertFalse(list.getRooms().get(1).isJoinable(), "the room of another mod version after it");

            published.withdraw();
            pollUntilUpdated(list, directories, clock);
            list.refresh();
            pollUntilUpdated(list, directories, clock);

            Assertions.assertEquals(1, list.getRooms().size(), "the withdrawn room is gone");
            Assertions.assertEquals("Newer duel", list.getRooms().getFirst().getDescription().getRoomName());
        }
    }

    @Test
    void update_should_drop_a_withdrawn_room_before_the_running_search_completes() throws IOException {
        InMemoryDatagramNetwork memory = new InMemoryDatagramNetwork();
        ManualNetworkClock clock = new ManualNetworkClock();
        SessionIdentity identity = createIdentity("1.0.0");

        try (LanNetwork hostNetwork = new LanNetwork(memory.open());
             LanNetwork clientNetwork = new LanNetwork(memory.open());
             LanRoomDirectory host = new LanRoomDirectory(hostNetwork, clock, identity, List.of());
             LanRoomDirectory client = new LanRoomDirectory(clientNetwork, clock, identity, List.of(hostNetwork.getLocalAddress()))) {
            List<LanRoomDirectory> directories = List.of(host, client);
            PublishedRoom published = host.publish(new RoomDescription("Duel at noon", "Crossing", 1, CAPACITY), "");
            RoomList<NetworkAddress> list = new RoomList<>(client);

            pollUntilUpdated(list, directories, clock);

            Assertions.assertEquals(1, list.getRooms().size());

            published.withdraw();
            client.poll();

            Assertions.assertFalse(list.update(), "the running search has not completed");
            Assertions.assertTrue(list.isSearching());
            Assertions.assertEquals(List.of(), list.getRooms(), "the withdrawn room left the list at once");

            host.publish(new RoomDescription("Second duel", "Crossing", 1, CAPACITY), "");
            pollUntilUpdated(list, directories, clock);

            Assertions.assertEquals("Second duel", list.getRooms().getFirst().getDescription().getRoomName(), "a room published again is listed");
        }
    }

    @Test
    void update_should_take_a_complete_search_at_once_and_start_the_next_after_the_interval() {
        ManualDirectory directory = new ManualDirectory();
        ManualNetworkClock clock = new ManualNetworkClock();
        RoomList<String> list = new RoomList<>(directory, clock, SEARCH_INTERVAL_MILLIS);

        clock.advance(ROUND_MILLIS);
        directory.completeLastSearch("First duel");

        Assertions.assertTrue(list.update(), "a complete search is taken before the interval passed");
        Assertions.assertEquals("First duel", list.getRooms().getFirst().getDescription().getRoomName());
        Assertions.assertFalse(list.isSearching());
        Assertions.assertEquals(1, directory.getSearchCount(), "no search before the interval passed");

        clock.advance(SEARCH_INTERVAL_MILLIS - 2 * ROUND_MILLIS);

        Assertions.assertFalse(list.update());
        Assertions.assertEquals(1, directory.getSearchCount());

        clock.advance(ROUND_MILLIS);

        Assertions.assertFalse(list.update());
        Assertions.assertTrue(list.isSearching(), "the next search starts once the interval passed since the last start");
        Assertions.assertEquals(2, directory.getSearchCount());

        list.refresh();

        Assertions.assertEquals(3, directory.getSearchCount(), "a refresh starts a search at once");
        Assertions.assertEquals("First duel", list.getRooms().getFirst().getDescription().getRoomName(), "the rooms stay until it completes");
    }

    @Test
    void constructor_should_refuse_a_negative_search_interval() {
        Assertions.assertThrows(IllegalArgumentException.class, () -> new RoomList<>(new ManualDirectory(), new ManualNetworkClock(), -1L));
    }
}
