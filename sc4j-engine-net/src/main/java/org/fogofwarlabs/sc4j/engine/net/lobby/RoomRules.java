package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.engine.game.GameSetup;
import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.net.discovery.PublishedRoom;
import org.fogofwarlabs.sc4j.net.discovery.RoomDescription;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decides at the host of a room what its members may change and how the game starts: whether a {@link RoomChange} is allowed, the room the
 * host keeps for it, whether the room is ready to start, the game setup built from the room at the start, and the map name and the mod's data
 * of the room's published description. Every change of the room's members passes the rules: a member's join ({@link RoomChange.Join}), also that
 * of the host when the room opens, and a member's leave ({@link RoomChange.Leave}) as well as the changes members request. The engine default is
 * {@link StandardRoomRules}; a mod extends it with its own limits and the parts of its setup the room does not hold. Only the host runs the
 * rules; a guest sees their outcome in the room the host announces.
 */
public interface RoomRules {
    /**
     * Checks a change that a member asks for, or the join of a member. The lobby refuses a host change ({@link RoomChange#isHostChange()}) of
     * another member than the host without a call of the rules. A guest whose join is refused is refused as if the room were full; if the join of
     * the host is refused, the room is not opened. A leave is not checked.
     *
     * @param room   the room
     * @param member the member that asks, or the joining member of a join
     * @param change the change
     * @return {@code true} if the host applies the change, {@code false} otherwise
     */
    boolean allows(@NotNull RoomState room, @NotNull RoomMember member, @NotNull RoomChange change);

    /**
     * Resolves an allowed change into the room the host keeps, for example a request of a team into the slot of that team the host picks, a
     * swap of two slots ({@link RoomChange#swapSlots}), or a map change with the slots and capacity of the new map ({@link RoomState#withSlots},
     * {@link RoomState#withCapacity}). The rules may combine changes; the host keeps the resulting room without another check and announces it.
     * <p>
     * A join whose resulting room is {@code null} or lacks the joining member is refused as in {@link #allows}; a leave whose resulting room is
     * {@code null} or still has the leaving member is applied as it is ({@link RoomChange#apply}).
     *
     * @param room   the room
     * @param member the member that asks, or the joining or leaving member of a join or leave
     * @param change the change, which the rules allow
     * @return the resulting room, by default the change applied to the room ({@link RoomChange#apply}), or {@code null} to apply none
     */
    default @Nullable RoomState resolve(@NotNull RoomState room, @NotNull RoomMember member, @NotNull RoomChange change) {
        return change.apply(room, member);
    }

    /**
     * Checks whether the room's game can start as far as the room goes; the lobby also waits until every member reaches every other.
     *
     * @param room the room
     * @return {@code true} if the game can start, {@code false} otherwise
     */
    boolean isReadyToStart(@NotNull RoomState room);

    /**
     * Creates the game setup of the room at the start. The slot options ({@link RoomSlot#getOptions()}) stay in the room; rules that need them
     * in the game put them into the setup.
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
     * Creates the mod's data of the room's published description, for example its game type, which a room list shows before a guest joins the
     * room.
     *
     * @param room the room
     * @return the data, at most {@value RoomDescription#MAXIMUM_MOD_DATA_LENGTH} bytes
     */
    byte @NotNull [] describe(@NotNull RoomState room);
}
