package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.engine.lockstep.LockstepPeer;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.fogofwarlabs.sc4j.net.LatencyEstimate;
import org.fogofwarlabs.sc4j.net.PeerReachability;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.List;

/**
 * Holds this machine's part of a room on a {@link GameNetwork} before its game starts: the host's ({@link LobbyHost}) or a guest's
 * ({@link LobbyGuest}). It is the engine's {@link GameStartSource}.
 * <p>
 * It gives the room as the host announced it ({@link RoomState}), this machine's member, the room's chat, why the lobby ended for a guest, the start
 * and the round trip time to each member's machine. It asks for changes of the room ({@link RoomChange}), which the host applies if its rules allow
 * them, and sends chat lines. Its listeners ({@link #addListener}) hear the announced rooms, the members that join and leave, the map states,
 * the chat lines, the lobby's state and the start.
 * <p>
 * A lobby is not thread-safe and never blocks: its owner polls it ({@link #poll()}) on the thread that polls the network, and closes it.
 *
 * @param <A> the type of the network's addresses
 */
public interface GameLobby<A> extends GameStartSource<A> {
    /**
     * The most chat lines a lobby keeps.
     */
    int MAXIMUM_CHAT_LINES = 100;

    /**
     * @return {@code true} if this machine hosts the room, {@code false} otherwise (it joined)
     */
    boolean isHost();

    /**
     * @return the network of the lobby
     */
    @Override
    @NotNull GameNetwork<A> getNetwork();

    /**
     * @return the state of the lobby at this machine
     */
    @NotNull LobbyState getLobbyState();

    /**
     * @return the room as the host announced it last, or {@code null} while a guest has not heard it
     */
    @Nullable RoomState findRoom();

    /**
     * @return this machine's member, or {@code null} while this machine holds no place in the room
     */
    @Nullable RoomMember findLocalMember();

    /**
     * @return the room's chat lines this machine received, the oldest first, at most {@value #MAXIMUM_CHAT_LINES}
     */
    @NotNull List<@NotNull RoomChatLine> getChat();

    /**
     * @return why the lobby ended for this guest before the start, or {@code null} while it did not
     */
    @Nullable LobbyFailure findFailure();

    /**
     * @return the started game, the same on every machine, or {@code null} before the start
     */
    @Override
    @Nullable NetworkGameStart<A> findStart();

    /**
     * Returns the round trip time to a member's machine: the one the network last measured ({@link PeerReachability#getLatencyEstimate}), or
     * between the host and a guest on a network that measures none, the one their lobby connection measured.
     *
     * @param peer the member's participant
     * @return the round trip time, or {@link LatencyEstimate#UNKNOWN} for this machine's member, a member this machine does not reach and
     *         before a measurement
     */
    @NotNull LatencyEstimate getLatencyEstimate(@NotNull LockstepPeer peer);

    /**
     * Adds a listener of the lobby. Listeners are called in the order they were added; a listener added during a notification hears the next one.
     *
     * @param listener the listener
     */
    void addListener(@NotNull LobbyListener<A> listener);

    /**
     * Removes a listener that {@link #addListener} added.
     *
     * @param listener the listener
     */
    void removeListener(@NotNull LobbyListener<A> listener);


    /**
     * Asks for a change of the room: the host applies it at once if its rules allow it, a guest sends it to the host, whose rules decide.
     *
     * @param change the change
     * @return {@code true} if the host applied the change or the guest sent it, {@code false} if the host's rules refused it
     * @throws IOException           if a message cannot be written
     * @throws IllegalStateException if this machine is not in an open room
     */
    boolean request(@NotNull RoomChange change) throws IOException;

    /**
     * Sends a chat line to every member of the room; the host relays a guest's line.
     *
     * @param text the text, at most {@value RoomChatLine#MAXIMUM_TEXT_LENGTH} characters (longer text is cut)
     * @throws IOException           if a message cannot be written
     * @throws IllegalStateException if this machine is not in an open room
     */
    void sendChat(@NotNull String text) throws IOException;

    /**
     * Handles the waiting messages, transfers and reachability of the room's members. After the start the lobby keeps answering while it is
     * polled until the start reached every member, and leaves the connections to the peers to the game.
     *
     * @throws IOException if the network fails
     */
    @Override
    void poll() throws IOException;

    /**
     * Closes the lobby: its connections (the other ends are told), its transfers and its ports. Before the start the peers it connected are
     * disconnected and a guest leaves the room. A port that cannot be closed is logged and ignored; calling it again does nothing.
     */
    @Override
    void close();
}
