package org.fogofwarlabs.sc4j.engine.net.lobby;

/**
 * Names the state of a {@link GameLobby} at this machine.
 */
public enum LobbyState {
    /**
     * This machine connects to the host or waits for its answer.
     */
    JOINING,
    /**
     * The machine is in the room: the members and their slots may change.
     */
    OPEN,
    /**
     * The host started the game ({@link GameLobby#findStart()}).
     */
    STARTED,
    /**
     * The host or the network refused the join ({@link GameLobby#findFailure()}).
     */
    REFUSED,
    /**
     * The connection to the host ended before the game started, or the lobby was closed.
     */
    CLOSED
}
