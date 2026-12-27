package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Hears what happens in a room's lobby at this machine ({@link GameLobby#addListener}): the rooms the host announces, the members that join
 * and leave, a member's map state and download progress, the chat lines, the lobby's state and the start. The lobby calls its listeners on the
 * thread that polls it, during its own calls ({@link GameLobby#poll()}, {@link GameLobby#request}, {@link GameLobby#sendChat}, the host's
 * kick and start, {@link GameLobby#close()}), in the order they were added. Every method does nothing by default.
 *
 * @param <A> the type of the network's addresses
 */
public interface LobbyListener<A> {
    /**
     * Called when the room changed: the host announced another room. The members that joined or left and the changed map states follow
     * ({@link #onMemberLeft}, {@link #onMemberJoined}, {@link #onMapStateChanged}).
     *
     * @param previous the room before, or {@code null} for the first room a guest hears
     * @param current  the room now
     */
    default void onRoomChanged(@Nullable RoomState previous, @NotNull RoomState current) {
    }

    /**
     * Called when a member left the room, or was removed from it.
     *
     * @param room   the room without the member
     * @param member the member as it was in the room before
     */
    default void onMemberLeft(@NotNull RoomState room, @NotNull RoomMember member) {
    }

    /**
     * Called when a member joined the room.
     *
     * @param room   the room with the member
     * @param member the member
     */
    default void onMemberJoined(@NotNull RoomState room, @NotNull RoomMember member) {
    }

    /**
     * Called when a member's map state or map progress changed ({@link RoomMember#getMapState()}, {@link RoomMember#getMapProgress()}).
     *
     * @param room   the room
     * @param member the member with its new map state and progress
     */
    default void onMapStateChanged(@NotNull RoomState room, @NotNull RoomMember member) {
    }

    /**
     * Called when this machine received a chat line of the room, its own included.
     *
     * @param line the chat line
     */
    default void onChatLine(@NotNull LobbyChatLine line) {
    }

    /**
     * Called when the state of the lobby at this machine changed.
     *
     * @param previous the state before
     * @param current  the state now
     */
    default void onLobbyStateChanged(@NotNull LobbyState previous, @NotNull LobbyState current) {
    }

    /**
     * Called when the room's game started: the lobby's state is {@link LobbyState#STARTED} already, and the listeners hear the change of the
     * state next ({@link #onLobbyStateChanged}).
     *
     * @param start the started game, the same on every machine
     */
    default void onStarted(@NotNull NetworkGameStart<A> start) {
    }
}
