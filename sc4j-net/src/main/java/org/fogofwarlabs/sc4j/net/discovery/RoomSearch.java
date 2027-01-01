package org.fogofwarlabs.sc4j.net.discovery;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Holds one search of a {@link RoomDirectory} for the rooms of the run's mod: it asks every source of rooms the network has (the machines of
 * a local network, the nodes of an overlay) and collects the answers. The rooms of this machine's session identity are the joinable ones
 * ({@link #getRooms()}); the rooms of another version or content of the mod are listed apart with the refusal their hosts give this machine
 * ({@link #getOtherRooms()}). A search is complete when every source answered or failed, or the directory's answer time passed; a complete
 * search does not change any more, and a new search ({@link RoomDirectory#search()}) refreshes the list. A running search also learns the
 * rooms their hosts withdraw ({@link #isWithdrawn}), so that a list drops them before the search completes. The directory's poll carries the
 * search out.
 *
 * @param <A> the type of the network's addresses
 */
public interface RoomSearch<A> {
    /**
     * @return {@code true} if every source of rooms answered or failed, or the answer time passed, {@code false} otherwise
     */
    boolean isComplete();

    /**
     * @return {@code true} if the search is complete and no source of rooms could be asked, {@code false} otherwise
     */
    boolean isFailed();

    /**
     * Returns the rooms of this machine's session identity found so far. The list is complete when {@link #isComplete()} is {@code true}.
     *
     * @return the rooms, in the order the network lists them
     */
    @NotNull List<@NotNull FoundRoom<A>> getRooms();

    /**
     * Returns the rooms of another version or content of the run's mod found so far, each with the refusal its host gives this machine
     * ({@link FoundRoom#findJoinRefusal()}). The list is complete when {@link #isComplete()} is {@code true}.
     *
     * @return the rooms, in the order the network lists them
     */
    @NotNull List<@NotNull FoundRoom<A>> getOtherRooms();

    /**
     * Tests whether the host of a room told this search that it withdrew the room, for a room found by an earlier search of the same directory.
     * A room the host published again after its withdrawal is not withdrawn. The default is for a network whose hosts tell no withdrawal.
     *
     * @param room the room
     * @return {@code true} if the room's host withdrew it while this search ran, {@code false} otherwise
     */
    default boolean isWithdrawn(@NotNull FoundRoom<A> room) {
        return false;
    }
}
