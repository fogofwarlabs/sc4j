package org.fogofwarlabs.sc4j.engine.mod;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.beaconlink.api.LinkParticipant;
import org.fogofwarlabs.sc4j.net.discovery.FoundRoom;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.InetSocketAddress;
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
     * {@code :port} or {@code port} for a network address, whose host is resolved while parsing (it stays unresolved when the name is unknown).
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

        return new JoinTarget(trimmed, new InetSocketAddress(host, port), null);
    }

    /**
     * Creates a {@link JoinTarget} instance of a room at a network address.
     *
     * @param address the address of the room
     * @return the created {@link JoinTarget} instance
     */
    public static @NotNull JoinTarget ofAddress(@NotNull InetSocketAddress address) {
        return new JoinTarget(address.getHostString() + PORT_SEPARATOR + address.getPort(), address, null);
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

        return new JoinTarget(BEACON_LINK_PREFIX + roomId, null, roomId);
    }

    private static @NotNull String createRoomId(@NotNull FoundRoom<LinkParticipant> room) {
        return HexFormat.of().formatHex(room.getHost().getBytes()) + ROOM_NUMBER_SEPARATOR + Long.toHexString(room.getNumber());
    }


    private final @NotNull String text;
    private final @Nullable InetSocketAddress address;
    private final @Nullable String beaconLinkRoom;

    /**
     * Creates a {@link JoinTarget} instance.
     *
     * @param text           the text form
     * @param address        the network address, or {@code null} for a Beacon.Link room
     * @param beaconLinkRoom the Beacon.Link room id, or {@code null} for a network address
     */
    private JoinTarget(@NotNull String text, @Nullable InetSocketAddress address, @Nullable String beaconLinkRoom) {
        this.text           = text;
        this.address        = address;
        this.beaconLinkRoom = beaconLinkRoom;
    }

    /**
     * @return the network address of the room, or {@code null} for a Beacon.Link room
     */
    public @Nullable InetSocketAddress findAddress() {
        return this.address;
    }

    /**
     * @return the id of the Beacon.Link room, or {@code null} for a network address
     */
    public @Nullable String findBeaconLinkRoom() {
        return this.beaconLinkRoom;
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
