package org.fogofwarlabs.sc4j.beaconlink.client;

import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentityMismatch;
import org.fogofwarlabs.sc4j.beaconlink.api.HostedRoom;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomSearch;
import org.fogofwarlabs.sc4j.beaconlink.channel.EphemeralKeyPair;
import org.fogofwarlabs.sc4j.beaconlink.protocol.message.NodeEndpoint;
import org.fogofwarlabs.sc4j.beaconlink.protocol.room.AdvertisedRoomBody;
import org.fogofwarlabs.sc4j.beaconlink.protocol.room.ModFingerprint;
import org.fogofwarlabs.sc4j.beaconlink.protocol.room.RoomAdvertisement;
import org.fogofwarlabs.sc4j.beaconlink.protocol.room.RoomKey;
import org.fogofwarlabs.sc4j.net.discovery.JoinRefusal;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * Holds the rooms of a client's session: the rooms it publishes in its mod's topic ({@link ClientHostedRoom}), the room searches it runs
 * ({@link ClientRoomSearch}), and the home nodes of the hosts of the rooms its searches found, which a join registers at when the session
 * shares no node with the host. It compares the session identities of other runs with the run's, for the joins of its rooms and for the
 * rooms its searches find.
 */
final class ClientRooms {
    /**
     * The most rooms whose host's home nodes the session remembers from its searches, for joins.
     */
    private static final int MAXIMUM_ROOM_CONTACTS = 1024;

    /**
     * Reads the session identity of a fingerprint, the identity's wire form.
     *
     * @param fingerprint the fingerprint
     * @return the session identity, or {@code null} if the fingerprint is no session identity (the launcher's, for example)
     */
    static @Nullable SessionIdentity readIdentity(@NotNull ModFingerprint fingerprint) {
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(fingerprint.getBytes()))) {
            SessionIdentity identity = SessionIdentity.read(input);

            return input.available() > 0 ? null : identity;
        } catch (IOException exception) {
            return null;
        }
    }


    private final @NotNull BeaconLinkClient client;
    private final @NotNull RandomGenerator random;
    private final @NotNull SecureRandom keyRandom;

    private final @NotNull List<@NotNull ClientHostedRoom> rooms;

    private final @NotNull List<@NotNull ClientRoomSearch> searches;
    private final @NotNull LinkedHashMap<@NotNull RoomKey, @NotNull List<@NotNull NodeEndpoint>> roomContacts;

    /**
     * Creates a {@link ClientRooms} instance without rooms or searches.
     *
     * @param client    the client whose session holds the rooms
     * @param random    the source of room numbers
     * @param keyRandom the source of the join keys of private rooms
     */
    ClientRooms(@NotNull BeaconLinkClient client, @NotNull RandomGenerator random, @NotNull SecureRandom keyRandom) {
        this.client    = client;
        this.random    = random;
        this.keyRandom = keyRandom;

        this.rooms = new ArrayList<>();

        this.searches     = new ArrayList<>();
        this.roomContacts = new LinkedHashMap<>();
    }

    /**
     * Returns the home nodes of a room's host that the newest advertisement a search found named.
     *
     * @param room the room
     * @return the host's home nodes, empty if no search found the room
     */
    @NotNull List<@NotNull NodeEndpoint> getContacts(@NotNull RoomKey room) {
        return this.roomContacts.getOrDefault(room, List.of());
    }

    /**
     * Finds a room the session holds.
     *
     * @param number the room number
     * @return the room, or {@code null} if the session holds no room of that number that is not withdrawn
     */
    @Nullable ClientHostedRoom find(long number) {
        for (ClientHostedRoom room : this.rooms) {
            if (room.getNumber() == number && !room.isWithdrawn()) {
                return room;
            }
        }

        return null;
    }

    /**
     * Compares another run's session identity, in its fingerprint form, with this run's: the refusal a host gives a guest that differs, or this
     * run's search a room that differs. A fingerprint that is no session identity gives {@link JoinRefusal#PROTOCOL_VERSION}; otherwise, when
     * this run is the launcher, the refusal is {@link JoinRefusal#MOD_ID}.
     *
     * @param other the other run's fingerprint
     * @return the first differing part as a refusal, or {@code null} if the identities are equal
     */
    @Nullable JoinRefusal findJoinRefusal(@NotNull ModFingerprint other) {
        SessionIdentity session = this.client.getIdentity().findSession();
        SessionIdentity otherIdentity = readIdentity(other);

        if (otherIdentity == null) {
            return JoinRefusal.PROTOCOL_VERSION;
        }

        if (session == null) {
            return JoinRefusal.MOD_ID;
        }

        SessionIdentityMismatch mismatch = session.findMismatch(otherIdentity);

        return mismatch == null ? null : JoinRefusal.of(mismatch);
    }

    /**
     * Creates an {@link AdvertisedRoomBody} instance of a room of this session: the run's fingerprint with the room's settings.
     *
     * @param settings the room's settings
     * @param joinKey  the private room's join key, or {@code null} for a public room
     * @return the created {@link AdvertisedRoomBody} instance
     * @throws IllegalArgumentException if a name is longer than the room advertisement allows or the capacity is too large
     */
    @NotNull AdvertisedRoomBody createDescription(@NotNull RoomDescription settings, byte @Nullable [] joinKey) {
        return new AdvertisedRoomBody(this.client.getFingerprint(), settings.getRoomName(), settings.getHostName(), settings.getMapName(),
                                      settings.getMemberCount(), settings.getCapacity(), settings.isStarted(), joinKey, settings.getModData());
    }


    /**
     * Starts publishing a room at every registered node; the session refreshes it until it is withdrawn or the session closes. A room with a
     * password is private: its advertisement says so, and its host refuses a guest that does not prove the password; the password itself is
     * never sent.
     *
     * @param description the room's description; its privacy follows from the password
     * @param password    the password a guest must prove, empty for a public room
     * @return the published room
     * @throws IllegalArgumentException if a name is longer than the room advertisement allows
     */
    @NotNull HostedRoom publish(@NotNull RoomDescription description, @NotNull String password) {
        EphemeralKeyPair joinKey = password.isEmpty() ? null : EphemeralKeyPair.generate(this.keyRandom);
        ClientHostedRoom room = new ClientHostedRoom(this.client, this.random.nextLong() & RoomKey.MAXIMUM_NUMBER,
                                                     description.withPrivate(joinKey != null), password, joinKey, this.client.getEpochMillis());

        this.rooms.add(room);

        return room;
    }

    /**
     * Starts a search for the rooms of the run's mod at every registered node, and at the nodes that register while it runs. Rooms with another
     * session identity are found apart from the rooms that the run can join.
     *
     * @return the search
     */
    @NotNull LinkRoomSearch search() {
        ClientRoomSearch search = new ClientRoomSearch(this.client);

        this.searches.add(search);

        return search;
    }

    /**
     * Remembers the home nodes of a room's host from the newest advertisement a search found, for a join.
     *
     * @param advertisement the advertisement
     */
    void rememberContacts(@NotNull RoomAdvertisement advertisement) {
        RoomKey key = advertisement.getKey();

        this.roomContacts.remove(key);

        if (this.roomContacts.size() >= MAXIMUM_ROOM_CONTACTS) {
            this.roomContacts.remove(this.roomContacts.keySet().iterator().next());
        }

        this.roomContacts.put(key, advertisement.getHomeNodes());
    }

    /**
     * Carries out the due work of the rooms (publication, refresh and withdrawal) and of the searches (room listings), and drops the finished
     * ones.
     *
     * @param nowMillis the protocol clock time
     */
    void maintain(long nowMillis) {
        for (ClientHostedRoom room : this.rooms) {
            room.maintain(nowMillis);
        }

        this.rooms.removeIf(ClientHostedRoom::isFinished);

        for (ClientRoomSearch search : this.searches) {
            search.maintain();
        }

        this.searches.removeIf(ClientRoomSearch::isComplete);
    }

    /**
     * Withdraws every published room without waiting for answers.
     */
    void withdrawAll() {
        for (ClientHostedRoom room : this.rooms) {
            room.withdrawAtClose();
        }
    }

    /**
     * Forgets every room and search.
     */
    void clear() {
        this.rooms.clear();
        this.searches.clear();
    }
}
