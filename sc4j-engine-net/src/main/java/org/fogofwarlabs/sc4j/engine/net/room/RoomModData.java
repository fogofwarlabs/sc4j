package org.fogofwarlabs.sc4j.engine.net.room;

import org.fogofwarlabs.sc4j.engine.net.lobby.RoomRules;
import org.fogofwarlabs.sc4j.engine.net.lobby.RoomState;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the mod data of a room's published description ({@link RoomRules#describe}), which a room list shows before a guest joins the room,
 * for example the room's turn rate ({@link NetworkGameSettings#createTurnRateData()}).
 */
@FunctionalInterface
public interface RoomModData {
    /**
     * The mod data of a room that publishes none: an empty array.
     */
    @NotNull RoomModData NONE = room -> new byte[0];

    /**
     * Creates the mod data of a room.
     *
     * @param room the room
     * @return the data, at most {@value RoomDescription#MAXIMUM_MOD_DATA_LENGTH} bytes
     */
    byte @NotNull [] create(@NotNull RoomState room);
}
