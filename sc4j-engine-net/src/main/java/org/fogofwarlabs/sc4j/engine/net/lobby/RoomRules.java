package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.net.discovery.PublishedRoom;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides at the host of a room what its members may change and how the game starts: whether a {@link RoomChange} is allowed, the change the
 * host applies for it, whether the room is ready to start, the game setup built from the room at the start, and the map name and the mod's
 * data of the room's published description. The engine's default is {@link StandardRoomRules}; a mod extends it with its own limits (for
 * example the slots of its maps, its factions, its options) and the parts of its setup the room does not hold (for example a neutral slot of
 * the map). Only the host runs the rules; a guest sees their outcome in the room the host announces.
 */
public interface RoomRules {
    /**
     * Checks a change a member asks for. A host change ({@link RoomChange#isHostChange()}) of another member than the host is refused by the
     * lobby before the rules see it.
     *
     * @param room   the room
     * @param member the member that asks
     * @param change the change
     * @return {@code true} if the host applies the change, {@code false} otherwise
     */
    boolean allows(@NotNull RoomState room, @NotNull RoomMember member, @NotNull RoomChange change);

    /**
     * Resolves an allowed change into the change the host applies for the member, for example a request of a team into the slot of that team
     * the host picks, or into a swap of two slots ({@link RoomChange#swapSlots}). The host applies the resolved change without another check.
     *
     * @param room   the room
     * @param member the member that asks
     * @param change the change, which the rules allow
     * @return the change the host applies, by default the change itself, or {@code null} to apply none
     */
    default @Nullable RoomChange resolve(@NotNull RoomState room, @NotNull RoomMember member, @NotNull RoomChange change) {
        return change;
    }

    /**
     * Tells whether the room's game can start as far as the room goes; the lobby also waits until every member reaches every other.
     *
     * @param room the room
     * @return {@code true} if the game can start, {@code false} otherwise
     */
    boolean isReadyToStart(@NotNull RoomState room);

    /**
     * Creates the game setup of the room at the start.
     *
     * @param room the room
     * @param seed the seed of the game's random generator
     * @return the created {@link GameSetup} instance, with a player slot for every slot a member plays
     */
    @NotNull GameSetup createSetup(@NotNull RoomState room, long seed);

    /**
     * Names the room's map in the room's published description, which a room list shows, for example the title the map file holds. The host
     * refuses a change whose listed name the directory's room listing does not take ({@link PublishedRoom#update}).
     *
     * @param room the room
     * @return the listed map name, by default the name of the room's map reference ({@link MapReference#getName()})
     */
    default @NotNull String describeMap(@NotNull RoomState room) {
        return room.getMap().getName();
    }

    /**
     * Creates the mod's data of the room's published description, for example its game type, which a room list shows before a joiner is in the
     * room.
     *
     * @param room the room
     * @return the data, at most {@value RoomDescription#MAXIMUM_MOD_DATA_LENGTH} bytes
     */
    byte @NotNull [] describe(@NotNull RoomState room);
}
