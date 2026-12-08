package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.engine.net.game.NetworkGame;
import org.fogofwarlabs.sc4j.net.GameNetwork;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;

/**
 * Brings this machine to the start of a network game on a {@link GameNetwork}: what a {@link NetworkGame} needs of a lobby. The engine's
 * lobbies are {@link GameLobby}s ({@link LobbyHost}, {@link LobbyGuest}); a game with a lobby of its own (its own room protocol, a matchmaking
 * or a dedicated server) implements this interface and returns a start it creates with {@link NetworkGameStart}'s constructor, so that the
 * engine's network game runs from it with the rest of the engine standard (transport, session, messages, start barrier, departures).
 * <p>
 * A source is not thread-safe and never blocks: its owner polls it ({@link #poll()}) on the thread that polls the network, and closes it.
 *
 * @param <A> the type of the network's addresses
 */
public interface GameStartSource<A> extends Closeable {
    /**
     * @return the network of the game
     */
    @NotNull GameNetwork<A> getNetwork();

    /**
     * @return the started game, the same on every machine, or {@code null} before the start
     */
    @Nullable NetworkGameStart<A> getStart();


    /**
     * Handles the waiting messages of the source. After the start the source keeps answering while it is polled, so that the start reaches
     * every participant, and leaves the connections to the peers to the game.
     *
     * @throws IOException if the network fails
     */
    void poll() throws IOException;

    /**
     * Closes the source and what it opened on the network; before the start this machine leaves the room. A port that cannot be closed is
     * logged and ignored; calling it again does nothing.
     */
    @Override
    void close();
}
