package org.fogofwarlabs.sc4j.net.discovery;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Holds one search of a {@link RoomDirectory} for the rooms of the run's mod: it asks every source of rooms the network has (the machines of
 * a local network, the nodes of an overlay) and collects the answers. The rooms of this machine's session identity are the joinable ones
 * ({@link #getRooms()}); the rooms of another version or content of the mod are listed apart with the refusal their hosts give this machine
 * ({@link #getOtherRooms()}). A search is complete when every source answered or failed, or the directory's answer time passed; a complete
 * search does not change any more, and a new search ({@link RoomDirectory#search()}) refreshes the list. The directory's poll carries the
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
     * ({@link FoundRoom#getJoinRefusal()}). The list is complete when {@link #isComplete()} is {@code true}.
     *
     * @return the rooms, in the order the network lists them
     */
    @NotNull List<@NotNull FoundRoom<A>> getOtherRooms();
}
