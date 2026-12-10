package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.jetbrains.annotations.NotNull;

/**
 * Holds the engine's default room rules: a change is allowed by its default checks ({@link RoomChange#isAllowed}), the room is ready to start
 * once every member has the map and is ready, the setup is the room's ({@link RoomState#createSetup}) and the published description lists the
 * name of the room's map reference ({@link RoomRules#describeMap}) and carries no mod data. A mod extends it and overrides the parts it
 * decides itself.
 */
public class StandardRoomRules implements RoomRules {
    private static final byte @NotNull [] NO_MOD_DATA = new byte[0];

    /**
     * Creates a {@link StandardRoomRules} instance.
     */
    public StandardRoomRules() {
    }

    /**
     * Checks a change a member asks for by its default checks ({@link RoomChange#isAllowed}).
     *
     * @param room   the room
     * @param member the member that asks
     * @param change the change
     * @return {@code true} if the host applies the change, {@code false} otherwise
     */
    @Override
    public boolean allows(@NotNull RoomState room, @NotNull RoomMember member, @NotNull RoomChange change) {
        return change.isAllowed(room, member);
    }

    /**
     * Checks whether the room's game can start: every member has the room's map and is ready.
     *
     * @param room the room
     * @return {@code true} if the game can start, {@code false} otherwise
     */
    @Override
    public boolean isReadyToStart(@NotNull RoomState room) {
        for (RoomMember member : room.getMembers()) {
            if (!member.isReady() || member.getMapState() != LobbyMapState.PRESENT) {
                return false;
            }
        }

        return true;
    }

    /**
     * Creates the game setup of the room at the start: the room's own setup ({@link RoomState#createSetup}).
     *
     * @param room the room
     * @param seed the seed of the game's random generator
     * @return the created {@link GameSetup} instance
     */
    @Override
    public @NotNull GameSetup createSetup(@NotNull RoomState room, long seed) {
        return room.createSetup(seed);
    }

    /**
     * Creates the mod's data of the room's published description: none.
     *
     * @param room the room
     * @return an empty array
     */
    @Override
    public byte @NotNull [] describe(@NotNull RoomState room) {
        return NO_MOD_DATA;
    }
}
