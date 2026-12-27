/**
 * Defines the engine's room and lobby on a {@link org.fogofwarlabs.sc4j.net.GameNetwork}, the same on every network.
 * <p>
 * The room ({@link org.fogofwarlabs.sc4j.engine.net.lobby.RoomState}) is the draft of the game setup: map, player slots, members, options and
 * session rules. Its changes ({@link org.fogofwarlabs.sc4j.engine.net.lobby.RoomChange}) pass the host's rules
 * ({@link org.fogofwarlabs.sc4j.engine.net.lobby.RoomRules}, by default {@link org.fogofwarlabs.sc4j.engine.net.lobby.StandardRoomRules}).
 * The host and guest lobbies ({@link org.fogofwarlabs.sc4j.engine.net.lobby.LobbyHost},
 * {@link org.fogofwarlabs.sc4j.engine.net.lobby.LobbyGuest}) exchange reliable messages on the network's lobby port, with the join check
 * ({@link org.fogofwarlabs.sc4j.engine.net.lobby.JoinCheck}), failures as values ({@link org.fogofwarlabs.sc4j.engine.net.lobby.LobbyFailure}),
 * chat and kick. The room's map is streamed over the transfer port to a member that misses it
 * ({@link org.fogofwarlabs.sc4j.engine.net.lobby.MapExchange}, {@link org.fogofwarlabs.sc4j.engine.net.lobby.MapReceiver}; by default
 * {@link org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps}), and so are files of other kinds a game adds
 * ({@link org.fogofwarlabs.sc4j.engine.net.lobby.LobbyFileKind}). {@link org.fogofwarlabs.sc4j.engine.net.lobby.MeshCheck} checks that every
 * member reaches every other, and the start ({@link org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart}) gives every machine the same
 * setup, session rules, participant addresses and room key.
 * <p>
 * A game with a lobby of its own implements {@link org.fogofwarlabs.sc4j.engine.net.lobby.GameStartSource} and creates the start itself.
 */
package org.fogofwarlabs.sc4j.engine.net.lobby;
