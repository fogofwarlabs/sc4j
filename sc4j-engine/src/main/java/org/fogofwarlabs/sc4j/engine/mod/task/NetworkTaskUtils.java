package org.fogofwarlabs.sc4j.engine.mod.task;

import org.fogofwarlabs.sc4j.engine.game.MapReference;
import org.fogofwarlabs.sc4j.engine.mod.ModException;
import org.fogofwarlabs.sc4j.engine.mod.room.ModRoomRules;
import org.fogofwarlabs.sc4j.engine.net.lobby.*;
import org.fogofwarlabs.sc4j.engine.session.SessionRules;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Holds the room steps of the engine's network tasks: the room of a map for two members whose other playing slots are computer players, the
 * check that a lobby has not ended and the ready request of a member.
 */
final class NetworkTaskUtils {
    /**
     * The members of a network task's room.
     */
    static final int MEMBER_COUNT = 2;

    /**
     * Creates a room without members on a map ({@link ModRoomRules#createRoom}) for {@value #MEMBER_COUNT} members: the members take the first
     * playing slots, and computer players every machine runs take the others.
     *
     * @param task         the name of the task, for the messages
     * @param rules        the room rules of the mod's games
     * @param map          the map, one of the mod's
     * @param sessionRules the rules of the game's session
     * @return the created {@link RoomState} instance
     * @throws ModException if the map has fewer than {@value #MEMBER_COUNT} playing slots
     */
    static @NotNull RoomState createRoom(@NotNull String task, @NotNull ModRoomRules rules, @NotNull MapReference map,
                                         @NotNull SessionRules sessionRules) throws ModException {
        RoomState room = rules.createRoom(map, MEMBER_COUNT, sessionRules);
        List<RoomSlot> slots = room.getSlots();

        if (slots.size() < MEMBER_COUNT) {
            throw ModException.create("The task {0} needs a map of two playing slots or more; {1} has {2}.", task, map.getName(), slots.size());
        }

        for (RoomSlot slot : slots.subList(MEMBER_COUNT, slots.size())) {
            room = room.withSlot(slot.withState(SlotState.COMPUTER));
        }

        return room;
    }

    /**
     * Checks that a lobby has not ended before the start: refused or closed.
     *
     * @param task  the name of the task, for the messages
     * @param lobby the lobby
     * @throws ModException if the lobby ended
     */
    static void checkLobby(@NotNull String task, @NotNull GameLobby<?> lobby) throws ModException {
        LobbyState state = lobby.getLobbyState();

        if (state == LobbyState.REFUSED || state == LobbyState.CLOSED) {
            LobbyFailure failure = lobby.findFailure();

            throw ModException.create("The room of the task {0} ended before the start: {1} {2}", task, state,
                                      failure == null ? "" : failure.describe(Locale.ROOT));
        }
    }

    /**
     * Requests that this machine's member is ready once it has the map and the room holds {@value #MEMBER_COUNT} members; requests nothing
     * before that or once the member is ready.
     *
     * @param lobby the lobby
     * @throws IOException if the request cannot be written
     */
    static void requestReady(@NotNull GameLobby<?> lobby) throws IOException {
        RoomMember local = lobby.findLocalMember();
        RoomState room = lobby.findRoom();

        if (local != null && room != null && !local.isReady() && local.getMapState() == LobbyMapState.PRESENT &&
            room.getMembers().size() == MEMBER_COUNT) {
            lobby.request(RoomChange.ready(true));
        }
    }


    private NetworkTaskUtils() {
    }
}
