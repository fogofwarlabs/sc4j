package org.fogofwarlabs.sc4j.net.discovery;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentity;
import org.fogofwarlabs.sc4j.base.identity.SessionIdentityMismatch;
import org.fogofwarlabs.sc4j.base.log.Logger;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.fogofwarlabs.sc4j.net.*;
import org.fogofwarlabs.sc4j.net.udp.LanNetwork;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.*;

/**
 * Lists the rooms of a local network on the discovery port of its {@link GameNetwork} ({@link GameNetwork#DISCOVERY_PORT}): the engine's
 * {@link RoomDirectory} of a {@link LanNetwork}. A search sends a query to the directory's query targets (by default the loopback address and
 * the broadcast address of every IPv4 interface, at the default port {@value LanNetwork#DEFAULT_PORT}, {@link #findBroadcastTargets}) every
 * {@value #QUERY_INTERVAL_MILLIS} ms and is complete {@value #SEARCH_MILLIS} ms after it started; every host there answers with its published
 * room. A found room's host is the answer's sender, where the room's lobby is reached. A room gets a random number when it is published; a room
 * that answers from several addresses of its machine is found once by it, at the address that answered first. The directory publishes one room
 * at a time; a join is the host's address, since a local network checks no join itself.
 * <p>
 * A host that withdraws its room sends a farewell to every address that queried it in the last {@value #SEARCH_MILLIS} ms; a running search
 * that receives it drops the room at once ({@link RoomSearch#isWithdrawn}) and does not find it again.
 * <p>
 * Wire format, big-endian, inside the port's datagrams: {@link #MAGIC} (two bytes), {@link #PROTOCOL_VERSION} (one byte) and the message type
 * (one byte); a query (type 1) has no body; a room (type 2) has the room's number (eight bytes), its {@link SessionIdentity} in its wire
 * form, the room name, the host's name and the map name (modified UTF-8), the member count and the capacity (one byte each), the flags (one
 * byte: bit 0 started, bit 1 private) and the mod data (a one-byte length and the bytes); a farewell (type 3) has the room's number (eight
 * bytes). Other datagrams are ignored.
 * <p>
 * The directory is not thread-safe and never blocks; its owner polls it ({@link #poll()}).
 */
public final class LanRoomDirectory implements RoomDirectory<NetworkAddress> {
    /**
     * The first two bytes of every discovery datagram.
     */
    public static final int MAGIC = 0x5344;
    /**
     * The protocol version of the discovery datagrams.
     */
    public static final int PROTOCOL_VERSION = 1;
    /**
     * The time between two queries of a running search.
     */
    public static final long QUERY_INTERVAL_MILLIS = 500L;
    /**
     * The time after which a search is complete.
     */
    public static final long SEARCH_MILLIS = 1500L;

    private static final @NotNull Logger LOGGER = Logger.of(LanRoomDirectory.class);
    private static final @NotNull SecureRandom RANDOM = new SecureRandom();

    private static final int HEADER_LENGTH = 4;
    private static final int QUERY_TYPE = 1;
    private static final int ROOM_TYPE = 2;
    private static final int FAREWELL_TYPE = 3;
    private static final int STARTED_FLAG = 1;
    private static final int PRIVATE_FLAG = 2;
    private static final int KNOWN_FLAGS = STARTED_FLAG | PRIVATE_FLAG;

    /**
     * Holds the room a directory publishes and its encoded answer, which the directory answers the queries with.
     */
    private final class LanPublishedRoom implements PublishedRoom {
        private final long number;

        private @NotNull RoomDescription description;
        private byte @NotNull [] answer;

        private boolean withdrawn;

        /**
         * Creates a {@link LanPublishedRoom} instance.
         *
         * @param description the room's description
         * @throws IllegalArgumentException if the description does not fit one discovery datagram
         */
        private LanPublishedRoom(@NotNull RoomDescription description) {
            this.number = RANDOM.nextLong();

            this.description = description;
            this.answer      = LanRoomDirectory.this.encodeRoom(this.number, description);

            this.withdrawn = false;
        }

        /**
         * @return the room's current description; it says the room is private if the room has a password
         */
        @Override
        public @NotNull RoomDescription getDescription() {
            return this.description;
        }

        /**
         * @return {@code true} if the room was withdrawn, {@code false} while it is published
         */
        @Override
        public boolean isWithdrawn() {
            return this.withdrawn;
        }


        /**
         * Replaces the room's description, for example its member count; the privacy stays the room's. The directory answers the queries with
         * the new description from its next poll on.
         *
         * @param description the new description
         * @throws IllegalArgumentException if the description does not fit one discovery datagram
         * @throws IllegalStateException    if the room was withdrawn
         */
        @Override
        public void update(@NotNull RoomDescription description) {
            if (this.withdrawn) {
                throw Exceptions.newIllegalStateException("The room {0} was withdrawn.", this.description);
            }

            RoomDescription changed = description.withPrivate(this.description.isPrivate());
            byte[] changedAnswer = LanRoomDirectory.this.encodeRoom(this.number, changed);

            this.description = changed;
            this.answer      = changedAnswer;
        }

        /**
         * Withdraws the room: the directory answers no query with it any more and sends a farewell to the addresses that queried it in the last
         * {@value LanRoomDirectory#SEARCH_MILLIS} ms. Calling it again does nothing.
         */
        @Override
        public void withdraw() {
            if (this.withdrawn) {
                return;
            }

            this.withdrawn = true;
            LanRoomDirectory.this.sendFarewells(this.number);
        }
    }

    /**
     * Holds one search: the rooms that answered its queries, each once.
     */
    private static final class LanRoomSearch implements RoomSearch<NetworkAddress> {
        private final @NotNull List<@NotNull FoundRoom<NetworkAddress>> rooms;
        private final @NotNull List<@NotNull FoundRoom<NetworkAddress>> otherRooms;
        private final @NotNull Set<@NotNull Long> withdrawnNumbers;

        private final long endMillis;
        private long queryMillis;

        private boolean queried;
        private boolean complete;

        private LanRoomSearch(long startMillis) {
            this.rooms            = new ArrayList<>();
            this.otherRooms       = new ArrayList<>();
            this.withdrawnNumbers = new HashSet<>();

            this.endMillis   = startMillis + SEARCH_MILLIS;
            this.queryMillis = startMillis;

            this.queried  = false;
            this.complete = false;
        }

        /**
         * @return {@code true} if the answer time passed, {@code false} otherwise
         */
        @Override
        public boolean isComplete() {
            return this.complete;
        }

        /**
         * @return {@code true} if the search is complete and no query could be sent, {@code false} otherwise
         */
        @Override
        public boolean isFailed() {
            return this.complete && !this.queried;
        }

        /**
         * @return the rooms of this machine's session identity found so far, in the order they first answered
         */
        @Override
        public @NotNull List<@NotNull FoundRoom<NetworkAddress>> getRooms() {
            return List.copyOf(this.rooms);
        }

        /**
         * @return the rooms of another version or content of the run's mod found so far, in the order they first answered
         */
        @Override
        public @NotNull List<@NotNull FoundRoom<NetworkAddress>> getOtherRooms() {
            return List.copyOf(this.otherRooms);
        }

        /**
         * Tests whether the host of a room sent this search a farewell.
         *
         * @param room the room
         * @return {@code true} if the room's host withdrew it while this search ran, {@code false} otherwise
         */
        @Override
        public boolean isWithdrawn(@NotNull FoundRoom<NetworkAddress> room) {
            return this.withdrawnNumbers.contains(room.getNumber());
        }


        private void add(@NotNull FoundRoom<NetworkAddress> found) {
            List<FoundRoom<NetworkAddress>> answered = found.findJoinRefusal() == null ? this.rooms : this.otherRooms;

            if (this.isWithdrawn(found)) {
                return;
            }

            for (int index = 0; index < answered.size(); index++) {
                FoundRoom<NetworkAddress> known = answered.get(index);

                if (known.getNumber() != found.getNumber()) {
                    continue;
                }

                if (known.getHost().equals(found.getHost())) {
                    answered.set(index, found);
                }

                return;
            }

            answered.add(found);
        }

        private void withdraw(long number) {
            this.rooms.removeIf(room -> room.getNumber() == number);
            this.otherRooms.removeIf(room -> room.getNumber() == number);
            this.withdrawnNumbers.add(number);
        }
    }

    /**
     * Finds the query targets of a local network: the loopback address and the broadcast address of every IPv4 interface that is up, at a port.
     *
     * @param port the port of the hosts' networks
     * @return the targets, the loopback address first
     */
    static @NotNull List<@NotNull NetworkAddress> findBroadcastTargets(int port) {
        Set<NetworkAddress> targets = new LinkedHashSet<>();

        targets.add(NetworkAddress.ofLoopback(port));

        try {
            for (LocalInterface localInterface : LocalInterface.findAll()) {
                if (localInterface.isLoopback()) {
                    continue;
                }

                for (NetworkAddress broadcast : localInterface.getBroadcastAddresses()) {
                    targets.add(broadcast.withPort(port));
                }
            }
        } catch (IOException exception) {
            LOGGER.warning("ROOMS: the network interfaces cannot be listed: {0}", exception.getMessage());
        }

        return List.copyOf(targets);
    }


    private final @NotNull DatagramLink<NetworkAddress> link;
    private final @NotNull NetworkAddress localAddress;
    private final @NotNull NetworkClock clock;

    private final @NotNull SessionIdentity identity;
    private final @NotNull List<@NotNull NetworkAddress> queryTargets;

    private final @NotNull ByteBuffer receiveBuffer;

    private final @NotNull List<@NotNull LanRoomSearch> searches;
    private final @NotNull Map<@NotNull NetworkAddress, @NotNull Long> querySources;
    private @Nullable LanPublishedRoom room;

    private boolean closed;

    /**
     * Creates a {@link LanRoomDirectory} instance that queries the loopback address and every broadcast address at the network's default port
     * ({@link #findBroadcastTargets}).
     *
     * @param network  the local network, whose discovery port the directory opens and closes
     * @param clock    the clock of the queries and answer times
     * @param identity this machine's session identity, which the published room runs and the found rooms are compared with
     * @throws IllegalStateException if the discovery port is open already
     */
    @OpenToMods("Uses the addresses of the machine only to ask for rooms.")
    public LanRoomDirectory(@NotNull GameNetwork<NetworkAddress> network, @NotNull NetworkClock clock, @NotNull SessionIdentity identity) {
        this(network, clock, identity, findBroadcastTargets(LanNetwork.DEFAULT_PORT));
    }

    /**
     * Creates a {@link LanRoomDirectory} instance.
     *
     * @param network      the local network, whose discovery port the directory opens and closes
     * @param clock        the clock of the queries and answer times
     * @param identity     this machine's session identity, which the published room runs and the found rooms are compared with
     * @param queryTargets the addresses a search's queries go to: broadcast addresses or hosts' addresses; copied
     * @throws IllegalStateException if the discovery port is open already
     */
    public LanRoomDirectory(@NotNull GameNetwork<NetworkAddress> network, @NotNull NetworkClock clock, @NotNull SessionIdentity identity,
                            @NotNull List<@NotNull NetworkAddress> queryTargets) {
        this.link         = network.openPort(GameNetwork.DISCOVERY_PORT);
        this.localAddress = network.getLocalAddress();
        this.clock        = clock;

        this.identity     = identity;
        this.queryTargets = List.copyOf(queryTargets);

        this.receiveBuffer = ByteBuffer.allocate(this.link.getMaximumDatagramLength());

        this.searches     = new ArrayList<>();
        this.querySources = new LinkedHashMap<>();
        this.room         = null;

        this.closed = false;
    }


    /**
     * Starts answering the queries with a room: the room this directory publishes until it is withdrawn.
     *
     * @param description the room's description; its privacy follows from the password
     * @param password    the password a guest must give, empty for a public room
     * @return the published room
     * @throws IllegalArgumentException if the description does not fit one discovery datagram
     * @throws IllegalStateException    if the directory publishes a room already or is closed
     */
    @Override
    public @NotNull PublishedRoom publish(@NotNull RoomDescription description, @NotNull String password) {
        LanPublishedRoom published = this.room;

        this.checkOpen();

        if (published != null && !published.isWithdrawn()) {
            throw Exceptions.newIllegalStateException("The directory publishes the room {0} already.", published.getDescription());
        }

        LanPublishedRoom created = new LanPublishedRoom(description.withPrivate(!password.isEmpty()));

        this.room = created;

        return created;
    }

    /**
     * Starts a search: its first query goes out with the next poll.
     *
     * @return the search
     * @throws IllegalStateException if the directory is closed
     */
    @Override
    public @NotNull RoomSearch<NetworkAddress> search() {
        this.checkOpen();

        LanRoomSearch search = new LanRoomSearch(this.clock.getMillis());

        this.searches.add(search);

        return search;
    }

    /**
     * Joins a room a search found: its host's address, since a local network checks no join itself.
     *
     * @param room     the room
     * @param password the password of a private room, ignored for a public room
     * @return the join
     * @throws IllegalArgumentException if the room is this machine's own
     */
    @Override
    public @NotNull RoomJoin<NetworkAddress> join(@NotNull FoundRoom<NetworkAddress> room, @NotNull String password) {
        if (room.getHost().equals(this.localAddress)) {
            throw Exceptions.newIllegalArgumentException("The room {0} is this machine's own.", room);
        }

        return RoomJoin.direct(room.getHost(), room.isPrivate() ? password : "");
    }

    /**
     * Handles the waiting datagrams (answers the queries with the published room, takes the answers of the running searches), sends the due
     * queries and completes the searches whose answer time passed.
     *
     * @throws IOException if the discovery port cannot receive or answer
     */
    @Override
    public void poll() throws IOException {
        if (this.closed) {
            return;
        }

        long nowMillis = this.clock.getMillis();

        while (true) {
            ByteBuffer buffer = this.receiveBuffer.clear();
            NetworkAddress source = this.link.receive(buffer);

            if (source == null) {
                break;
            }

            buffer.flip();
            this.handleDatagram(source, buffer, nowMillis);
        }

        this.querySources.values().removeIf(queryMillis -> nowMillis - queryMillis > SEARCH_MILLIS);

        for (LanRoomSearch search : this.searches) {
            if (nowMillis >= search.endMillis) {
                search.complete = true;
            } else if (nowMillis >= search.queryMillis) {
                search.queried |= this.sendQueries();
                search.queryMillis = nowMillis + QUERY_INTERVAL_MILLIS;
            }
        }

        this.searches.removeIf(LanRoomSearch::isComplete);
    }

    /**
     * Sends a query to every target; a target the system refuses (for example a broadcast address the system does not send to) is logged and
     * skipped.
     *
     * @return {@code true} if a query went to at least one target, {@code false} otherwise
     */
    private boolean sendQueries() {
        ByteBuffer query = ByteBuffer.allocate(HEADER_LENGTH);
        boolean sent = false;

        query.putShort((short) MAGIC).put((byte) PROTOCOL_VERSION).put((byte) QUERY_TYPE).flip();

        for (NetworkAddress target : this.queryTargets) {
            try {
                this.link.send(query.rewind(), target);
                sent = true;
            } catch (IOException exception) {
                LOGGER.debug("ROOMS: no query to {0}: {1}", target, exception.getMessage());
            }
        }

        return sent;
    }

    /**
     * Sends a farewell to every address that queried the published room in the last {@value #SEARCH_MILLIS} ms and forgets them; an address
     * the system refuses is logged and skipped.
     *
     * @param number the number of the withdrawn room
     */
    private void sendFarewells(long number) {
        ByteBuffer farewell = ByteBuffer.allocate(HEADER_LENGTH + Long.BYTES);
        long nowMillis = this.clock.getMillis();

        farewell.putShort((short) MAGIC).put((byte) PROTOCOL_VERSION).put((byte) FAREWELL_TYPE).putLong(number).flip();

        for (Map.Entry<NetworkAddress, Long> source : this.querySources.entrySet()) {
            if (nowMillis - source.getValue() > SEARCH_MILLIS) {
                continue;
            }

            try {
                this.link.send(farewell.rewind(), source.getKey());
            } catch (IOException exception) {
                LOGGER.debug("ROOMS: no farewell to {0}: {1}", source.getKey(), exception.getMessage());
            }
        }

        this.querySources.clear();
    }

    private void handleDatagram(@NotNull NetworkAddress source, @NotNull ByteBuffer datagram, long nowMillis) throws IOException {
        if (datagram.remaining() < HEADER_LENGTH || Short.toUnsignedInt(datagram.getShort()) != MAGIC ||
            Byte.toUnsignedInt(datagram.get()) != PROTOCOL_VERSION) {
            return;
        }

        int type = Byte.toUnsignedInt(datagram.get());
        LanPublishedRoom published = this.room;

        if (type == QUERY_TYPE && published != null && !published.isWithdrawn()) {
            this.querySources.put(source, nowMillis);
            this.link.send(ByteBuffer.wrap(published.answer), source);
        } else if (type == FAREWELL_TYPE && datagram.remaining() >= Long.BYTES) {
            long number = datagram.getLong();

            for (LanRoomSearch search : this.searches) {
                search.withdraw(number);
            }
        } else if (type == ROOM_TYPE && !this.searches.isEmpty()) {
            byte[] body = new byte[datagram.remaining()];

            datagram.get(body);

            FoundRoom<NetworkAddress> found = this.decodeRoom(source, body);

            for (LanRoomSearch search : this.searches) {
                if (found != null) {
                    search.add(found);
                }
            }
        }
    }

    /**
     * Encodes the room datagram that answers the queries.
     *
     * @param number      the room's number
     * @param description the room's description
     * @return the datagram
     * @throws IllegalArgumentException if a name is too long for its wire form or the datagram is longer than the discovery port carries
     */
    private byte @NotNull [] encodeRoom(long number, @NotNull RoomDescription description) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream output = new DataOutputStream(bytes);
        byte[] modData = description.getModData();

        try {
            output.writeShort(MAGIC);
            output.writeByte(PROTOCOL_VERSION);
            output.writeByte(ROOM_TYPE);
            output.writeLong(number);
            this.identity.write(output);
            output.writeUTF(description.getRoomName());
            output.writeUTF(description.getHostName());
            output.writeUTF(description.getMapName());
            output.writeByte(description.getMemberCount());
            output.writeByte(description.getCapacity());
            output.writeByte((description.isStarted() ? STARTED_FLAG : 0) | (description.isPrivate() ? PRIVATE_FLAG : 0));
            output.writeByte(modData.length);
            output.write(modData);
        } catch (IOException exception) {
            throw Exceptions.newIllegalArgumentException(exception, "A name of the room does not fit the room listing.");
        }

        if (bytes.size() > this.link.getMaximumDatagramLength()) {
            throw Exceptions.newIllegalArgumentException("The room takes {0} bytes, more than the {1} of a discovery datagram.",
                                                         bytes.size(), this.link.getMaximumDatagramLength());
        }

        return bytes.toByteArray();
    }

    /**
     * Decodes an answered room.
     *
     * @param source the answer's sender, the room's host
     * @param body   the datagram's bytes after the header
     * @return the room, or {@code null} if the bytes hold no room of the wire form
     */
    private @Nullable FoundRoom<NetworkAddress> decodeRoom(@NotNull NetworkAddress source, byte @NotNull [] body) {
        DataInputStream input = new DataInputStream(new ByteArrayInputStream(body));

        try {
            long number = input.readLong();
            SessionIdentity announced = SessionIdentity.read(input);
            String roomName = input.readUTF();
            String hostName = input.readUTF();
            String mapName = input.readUTF();
            int memberCount = input.readUnsignedByte();
            int capacity = input.readUnsignedByte();
            int flags = input.readUnsignedByte();
            byte[] modData = new byte[input.readUnsignedByte()];

            input.readFully(modData);

            if ((flags & ~KNOWN_FLAGS) != 0) {
                return null;
            }

            RoomDescription description = new RoomDescription(roomName, hostName, mapName,
                                                              memberCount, capacity,
                                                              (flags & STARTED_FLAG) != 0, (flags & PRIVATE_FLAG) != 0,
                                                              modData);
            SessionIdentityMismatch mismatch = announced.findMismatch(this.identity);

            return new FoundRoom<>(source, number, description,
                                   announced, null,
                                   mismatch == null ? null : JoinRefusal.of(mismatch), LatencyEstimate.UNKNOWN);
        } catch (IOException | IllegalArgumentException exception) {
            return null;
        }
    }

    private void checkOpen() {
        if (this.closed) {
            throw Exceptions.newIllegalStateException("The room directory is closed.");
        }
    }

    /**
     * Withdraws the published room, ends the searches and closes the discovery port. A port that cannot be closed is logged and ignored;
     * calling it again does nothing.
     */
    @Override
    public void close() {
        LanPublishedRoom published = this.room;

        if (this.closed) {
            return;
        }

        this.closed = true;

        if (published != null) {
            published.withdraw();
        }

        for (LanRoomSearch search : this.searches) {
            search.complete = true;
        }

        this.searches.clear();

        IgnoreException.execute(
                this.link::close
        );
    }
}
