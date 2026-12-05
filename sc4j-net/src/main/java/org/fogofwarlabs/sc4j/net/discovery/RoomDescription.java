package org.fogofwarlabs.sc4j.net.discovery;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * Describes a hosted game room as a room directory lists it: the room name, the host's name, the map name, how many members it has and can
 * take, whether its game started, whether it is private (joining it takes its password) and the mod's own data about the room (for example its
 * game type and speed), which the engine carries unread. The same description travels on every network ({@link RoomDirectory}).
 */
public final class RoomDescription {
    /**
     * The largest member count and capacity of a room.
     */
    public static final int MAXIMUM_MEMBERS = 0xFF;
    /**
     * The largest length of the mod's data about a room.
     */
    public static final int MAXIMUM_MOD_DATA_LENGTH = 64;

    private static final byte @NotNull [] NO_MOD_DATA = new byte[0];
    private static final int HASH_MULTIPLIER = 31;

    private final @NotNull String roomName;
    private final @NotNull String hostName;
    private final @NotNull String mapName;

    private final int memberCount;
    private final int capacity;

    private final boolean started;
    private final boolean privateRoom;

    private final byte @NotNull [] modData;

    /**
     * Creates a {@link RoomDescription} instance of a public room whose game has not started, without host name and mod data.
     *
     * @param roomName    the room name, not empty
     * @param mapName     the map name
     * @param memberCount the members in the room, {@code 0} to the capacity
     * @param capacity    the members the room takes at most, {@code 1} to {@value #MAXIMUM_MEMBERS}
     * @throws IllegalArgumentException if the room name is empty or a count is out of range
     */
    public RoomDescription(@NotNull String roomName, @NotNull String mapName, int memberCount, int capacity) {
        this(roomName, "", mapName, memberCount, capacity, false, false, NO_MOD_DATA);
    }

    /**
     * Creates a {@link RoomDescription} instance of a public room whose game has not started, without host name.
     *
     * @param roomName    the room name, not empty
     * @param mapName     the map name
     * @param memberCount the members in the room, {@code 0} to the capacity
     * @param capacity    the members the room takes at most, {@code 1} to {@value #MAXIMUM_MEMBERS}
     * @param modData     the mod's data about the room, at most {@value #MAXIMUM_MOD_DATA_LENGTH} bytes, copied
     * @throws IllegalArgumentException if the room name is empty, a count is out of range or the mod data is too long
     */
    public RoomDescription(@NotNull String roomName, @NotNull String mapName, int memberCount, int capacity, byte @NotNull [] modData) {
        this(roomName, "", mapName, memberCount, capacity, false, false, modData);
    }

    /**
     * Creates a {@link RoomDescription} instance of a public room without host name.
     *
     * @param roomName    the room name, not empty
     * @param mapName     the map name
     * @param memberCount the members in the room, {@code 0} to the capacity
     * @param capacity    the members the room takes at most, {@code 1} to {@value #MAXIMUM_MEMBERS}
     * @param started     whether the room's game started
     * @param modData     the mod's data about the room, at most {@value #MAXIMUM_MOD_DATA_LENGTH} bytes, copied
     * @throws IllegalArgumentException if the room name is empty, a count is out of range or the mod data is too long
     */
    public RoomDescription(@NotNull String roomName, @NotNull String mapName,
                           int memberCount, int capacity,
                           boolean started,
                           byte @NotNull [] modData) {
        this(roomName, "", mapName, memberCount, capacity, started, false, modData);
    }

    /**
     * Creates a {@link RoomDescription} instance.
     *
     * @param roomName    the room name, not empty
     * @param hostName    the host's name, empty if the network does not carry it
     * @param mapName     the map name
     * @param memberCount the members in the room, {@code 0} to the capacity
     * @param capacity    the members the room takes at most, {@code 1} to {@value #MAXIMUM_MEMBERS}
     * @param started     whether the room's game started
     * @param privateRoom whether joining the room takes its password
     * @param modData     the mod's data about the room, at most {@value #MAXIMUM_MOD_DATA_LENGTH} bytes, copied
     * @throws IllegalArgumentException if the room name is empty, a count is out of range or the mod data is too long
     */
    public RoomDescription(@NotNull String roomName, @NotNull String hostName, @NotNull String mapName,
                           int memberCount, int capacity,
                           boolean started, boolean privateRoom,
                           byte @NotNull [] modData) {
        if (roomName.isEmpty()) {
            throw Exceptions.newIllegalArgumentException("A room needs a name.");
        }

        if (capacity < 1 || capacity > MAXIMUM_MEMBERS || memberCount < 0 || memberCount > capacity) {
            throw Exceptions.newIllegalArgumentException("The members {0} and the capacity {1} of the room {2} are out of range.",
                                                         memberCount, capacity, roomName);
        }

        if (modData.length > MAXIMUM_MOD_DATA_LENGTH) {
            throw Exceptions.newIllegalArgumentException("The mod data has {0} bytes, more than {1}.", modData.length, MAXIMUM_MOD_DATA_LENGTH);
        }

        this.roomName = roomName;
        this.hostName = hostName;
        this.mapName  = mapName;

        this.memberCount = memberCount;
        this.capacity    = capacity;

        this.started     = started;
        this.privateRoom = privateRoom;

        this.modData = modData.clone();
    }

    /**
     * @return the room name
     */
    public @NotNull String getRoomName() {
        return this.roomName;
    }

    /**
     * @return the host's name, empty if the network does not carry it
     */
    public @NotNull String getHostName() {
        return this.hostName;
    }

    /**
     * @return the map name
     */
    public @NotNull String getMapName() {
        return this.mapName;
    }

    /**
     * @return the members in the room, the host included
     */
    public int getMemberCount() {
        return this.memberCount;
    }

    /**
     * @return the members the room takes at most
     */
    public int getCapacity() {
        return this.capacity;
    }

    /**
     * @return {@code true} if the room's game started, {@code false} otherwise
     */
    public boolean isStarted() {
        return this.started;
    }

    /**
     * @return {@code true} if joining the room takes its password, {@code false} otherwise
     */
    public boolean isPrivate() {
        return this.privateRoom;
    }

    /**
     * @return a copy of the mod's data about the room, empty if the mod gave none
     */
    public byte @NotNull [] getModData() {
        return this.modData.clone();
    }

    /**
     * @return {@code true} if the room's game has not started and the room has a free place, {@code false} otherwise
     */
    public boolean isOpen() {
        return !this.started && this.memberCount < this.capacity;
    }


    /**
     * Returns this description with another privacy.
     *
     * @param privateRoom whether joining the room takes its password
     * @return this description if it has the privacy, otherwise a copy with it
     */
    public @NotNull RoomDescription withPrivate(boolean privateRoom) {
        if (privateRoom == this.privateRoom) {
            return this;
        }

        return new RoomDescription(this.roomName, this.hostName, this.mapName,
                                   this.memberCount, this.capacity,
                                   this.started, privateRoom,
                                   this.modData);
    }

    /**
     * Compares two descriptions.
     *
     * @param other the other object
     * @return {@code true} if the other object is a {@link RoomDescription} with the same values, {@code false} otherwise
     */
    @Override
    public boolean equals(@Nullable Object other) {
        return other instanceof RoomDescription description &&
               this.roomName.equals(description.roomName) && this.hostName.equals(description.hostName) && this.mapName.equals(description.mapName) &&
               this.memberCount == description.memberCount && this.capacity == description.capacity &&
               this.started == description.started && this.privateRoom == description.privateRoom &&
               Arrays.equals(this.modData, description.modData);
    }

    /**
     * @return the hash code of the values
     */
    @Override
    public int hashCode() {
        int hash = this.roomName.hashCode();

        hash = HASH_MULTIPLIER * hash + this.hostName.hashCode();
        hash = HASH_MULTIPLIER * hash + this.mapName.hashCode();
        hash = HASH_MULTIPLIER * hash + this.memberCount;
        hash = HASH_MULTIPLIER * hash + this.capacity;
        hash = HASH_MULTIPLIER * hash + Boolean.hashCode(this.started);
        hash = HASH_MULTIPLIER * hash + Boolean.hashCode(this.privateRoom);

        return HASH_MULTIPLIER * hash + Arrays.hashCode(this.modData);
    }

    /**
     * @return the room name, the map and the members, for logs
     */
    @Override
    public @NotNull String toString() {
        return this.roomName + " (" + this.mapName + ", " + this.memberCount + "/" + this.capacity +
               (this.started ? ", started" : "") + (this.privateRoom ? ", private" : "") + ")";
    }
}
