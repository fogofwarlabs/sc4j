package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds the listeners of a lobby ({@link LobbyListener}) and tells them what changed. Each notification calls the listeners that were added
 * when it began, in the order they were added.
 *
 * @param <A> the type of the network's addresses
 */
final class LobbyListeners<A> {
    private final @NotNull List<@NotNull LobbyListener<A>> listeners;

    LobbyListeners() {
        this.listeners = new ArrayList<>();
    }

    void add(@NotNull LobbyListener<A> listener) {
        this.listeners.add(listener);
    }

    void remove(@NotNull LobbyListener<A> listener) {
        this.listeners.remove(listener);
    }


    /**
     * Tells the listeners that the room changed, then which members left and joined and whose map state changed between two rooms.
     */
    void notifyRoom(@Nullable RoomState previous, @NotNull RoomState current) {
        if (this.listeners.isEmpty() || current.equals(previous)) {
            return;
        }

        List<LobbyListener<A>> called = List.copyOf(this.listeners);

        for (LobbyListener<A> listener : called) {
            listener.onRoomChanged(previous, current);
        }

        if (previous == null) {
            return;
        }

        for (RoomMember member : previous.getMembers()) {
            if (current.findMember(member.getPeer()) == null) {
                for (LobbyListener<A> listener : called) {
                    listener.onMemberLeft(current, member);
                }
            }
        }

        for (RoomMember member : current.getMembers()) {
            RoomMember before = previous.findMember(member.getPeer());

            if (before == null) {
                for (LobbyListener<A> listener : called) {
                    listener.onMemberJoined(current, member);
                }
            } else if (before.getMapState() != member.getMapState() || before.getMapProgress() != member.getMapProgress()) {
                for (LobbyListener<A> listener : called) {
                    listener.onMapStateChanged(current, member);
                }
            }
        }
    }

    void notifyChat(@NotNull LobbyChatLine line) {
        for (LobbyListener<A> listener : List.copyOf(this.listeners)) {
            listener.onChatLine(line);
        }
    }

    void notifyState(@NotNull LobbyState previous, @NotNull LobbyState current) {
        if (previous == current) {
            return;
        }

        for (LobbyListener<A> listener : List.copyOf(this.listeners)) {
            listener.onLobbyStateChanged(previous, current);
        }
    }

    void notifyStart(@NotNull NetworkGameStart<A> start) {
        for (LobbyListener<A> listener : List.copyOf(this.listeners)) {
            listener.onStarted(start);
        }
    }
}
