package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.net.NetworkAddress;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.HexFormat;

/**
 * Names a game to join: a room at a network address ({@code host:port}, the host the loopback address when left out) or a Beacon.Link room
 * ({@code beaconlink:<room id>}). The room id of a found Beacon.Link room is its host's participant ({@link LinkParticipant#getBytes()}) and its
 * room number, each in hexadecimal, joined by {@code .} ({@link #ofBeaconLinkRoom(FoundRoom)}).
 */
public final class JoinTarget {
    /**
     * The prefix of the text form of a Beacon.Link room.
     */
    public static final @NotNull String BEACON_LINK_PREFIX = "beaconlink:";
    /**
     * The host of an address that names only its port.
     */
    public static final @NotNull String LOOPBACK_HOST = "127.0.0.1";

    private static final char PORT_SEPARATOR = ':';
    private static final char ROOM_NUMBER_SEPARATOR = '.';
    private static final int MINIMUM_PORT = 1;
    private static final int MAXIMUM_PORT = 0xFFFF;

    /**
     * Creates a {@link JoinTarget} instance from its text form: {@code beaconlink:<room id>} for a Beacon.Link room, else {@code host:port},
     * {@code :port} or {@code port} for a network address. A host name is kept as it is; {@link #lookUp()} finds its address.
     *
     * @param text the text form
     * @return the created {@link JoinTarget} instance
     * @throws IllegalArgumentException if the text names no room id, no port or a port outside {@code 1..65535}
     */
    public static @NotNull JoinTarget parse(@NotNull String text) {
        String trimmed = text.strip();

        if (trimmed.startsWith(BEACON_LINK_PREFIX)) {
            return ofBeaconLinkRoom(trimmed.substring(BEACON_LINK_PREFIX.length()));
        }

        int separator = trimmed.lastIndexOf(PORT_SEPARATOR);
        String host = separator <= 0 ? LOOPBACK_HOST : trimmed.substring(0, separator);
        int port;

        try {
            port = Integer.parseInt(trimmed.substring(separator + 1));
        } catch (NumberFormatException exception) {
            throw Exceptions.newIllegalArgumentException(exception, "The address {0} names no port.", text);
        }

        if (port < MINIMUM_PORT || port > MAXIMUM_PORT) {
            throw Exceptions.newIllegalArgumentException("The address {0} names a port outside {1}..{2}.", text, MINIMUM_PORT, MAXIMUM_PORT);
        }

        return new JoinTarget(trimmed, host, port, parseAddress(host, port), null);
    }

    /**
     * Creates a {@link JoinTarget} instance of a room at a network address.
     *
     * @param address the address of the room
     * @return the created {@link JoinTarget} instance
     */
    public static @NotNull JoinTarget ofAddress(@NotNull NetworkAddress address) {
        return new JoinTarget(address.toString(), "", address.getPort(), address, null);
    }

    /**
     * Creates a {@link JoinTarget} instance of a Beacon.Link room a search found, named by its room id.
     *
     * @param room the room
     * @return the created {@link JoinTarget} instance
     */
    public static @NotNull JoinTarget ofBeaconLinkRoom(@NotNull FoundRoom<LinkParticipant> room) {
        return ofBeaconLinkRoom(createRoomId(room));
    }

    /**
     * Creates a {@link JoinTarget} instance of a Beacon.Link room.
     *
     * @param roomId the id of the room
     * @return the created {@link JoinTarget} instance
     * @throws IllegalArgumentException if the room id is blank
     */
    public static @NotNull JoinTarget ofBeaconLinkRoom(@NotNull String roomId) {
        if (roomId.isBlank()) {
            throw Exceptions.newIllegalArgumentException("A Beacon.Link room id is not blank.");
        }

        return new JoinTarget(BEACON_LINK_PREFIX + roomId, "", 0, null, roomId);
    }

    private static @Nullable NetworkAddress parseAddress(@NotNull String host, int port) {
        try {
            return NetworkAddress.parse(host, port);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static @NotNull String createRoomId(@NotNull FoundRoom<LinkParticipant> room) {
        return HexFormat.of().formatHex(room.getHost().getBytes()) + ROOM_NUMBER_SEPARATOR + Long.toHexString(room.getNumber());
    }


    private final @NotNull String text;

    private final @NotNull String host;
    private final int port;
    private final @Nullable NetworkAddress address;

    private final @Nullable String beaconLinkRoom;

    /**
     * Creates a {@link JoinTarget} instance.
     *
     * @param text           the text form
     * @param host           the host that {@link #lookUp()} looks up, empty if the target needs no lookup
     * @param port           the port of the network address, {@code 0} for a Beacon.Link room
     * @param address        the network address, or {@code null} for a Beacon.Link room and for a host name that was not looked up
     * @param beaconLinkRoom the Beacon.Link room id, or {@code null} for a network address
     */
    private JoinTarget(@NotNull String text, @NotNull String host, int port, @Nullable NetworkAddress address, @Nullable String beaconLinkRoom) {
        this.text = text;

        this.host    = host;
        this.port    = port;
        this.address = address;

        this.beaconLinkRoom = beaconLinkRoom;
    }

    /**
     * @return the network address of the room, or {@code null} for a Beacon.Link room and for a host name that was not looked up ({@link #lookUp()})
     */
    public @Nullable NetworkAddress findAddress() {
        return this.address;
    }

    /**
     * @return the id of the Beacon.Link room, or {@code null} for a network address
     */
    public @Nullable String findBeaconLinkRoom() {
        return this.beaconLinkRoom;
    }

    /**
     * Looks up the host name of the target and waits for the answer. A target that needs no lookup is returned as it is.
     *
     * @return the target with its network address, or this target
     * @throws IOException if the host is unknown
     */
    @ClosedToMods("Use NetworkAccess.findAddresses.")
    public @NotNull JoinTarget lookUp() throws IOException {
        if (this.address != null || this.beaconLinkRoom != null) {
            return this;
        }

        return new JoinTarget(this.text, this.host, this.port, NetworkAddress.lookUp(this.host, this.port).getFirst(), null);
    }

    /**
     * Checks whether this target names a Beacon.Link room a search found.
     *
     * @param room the room
     * @return {@code true} if the target's room id is the room's ({@link #ofBeaconLinkRoom(FoundRoom)}), {@code false} otherwise
     */
    public boolean isBeaconLinkRoom(@NotNull FoundRoom<LinkParticipant> room) {
        return this.beaconLinkRoom != null && this.beaconLinkRoom.equals(createRoomId(room));
    }


    /**
     * @return the text form ({@link #parse})
     */
    @Override
    public @NotNull String toString() {
        return this.text;
    }
}
