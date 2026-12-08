/**
 * Defines the engine's room and lobby on a {@link org.fogofwarlabs.sc4j.net.GameNetwork}, the same on every network: the room as the
 * draft of the game setup ({@link org.fogofwarlabs.sc4j.engine.net.lobby.RoomState}: map, player slots, members, options, session rules),
 * changes of it ({@link org.fogofwarlabs.sc4j.engine.net.lobby.RoomChange}) that the host's rules check
 * ({@link org.fogofwarlabs.sc4j.engine.net.lobby.RoomRules}, by default {@link org.fogofwarlabs.sc4j.engine.net.lobby.StandardRoomRules}),
 * the host and guest lobbies over reliable messages on the network's lobby port ({@link org.fogofwarlabs.sc4j.engine.net.lobby.LobbyHost},
 * {@link org.fogofwarlabs.sc4j.engine.net.lobby.LobbyGuest}) with the join check and its refusals as values
 * ({@link org.fogofwarlabs.sc4j.engine.net.lobby.JoinCheck}, {@link org.fogofwarlabs.sc4j.engine.net.lobby.LobbyFailure}), chat and kick,
 * the room's map streamed over the transfer port to a member that misses it, into the receiver the member's maps choose
 * ({@link org.fogofwarlabs.sc4j.engine.net.lobby.MapExchange}, {@link org.fogofwarlabs.sc4j.engine.net.lobby.MapReceiver}; by default
 * {@link org.fogofwarlabs.sc4j.engine.net.lobby.FolderLobbyMaps} over the {@link org.fogofwarlabs.sc4j.engine.map.storage.MapFolders} of a
 * mod), the check that every member reaches every other
 * ({@link org.fogofwarlabs.sc4j.engine.net.lobby.MeshCheck}), and the start that hands every machine the same setup, seed, session rules,
 * participant addresses and, on a network that does not authenticate its datagrams itself, the room key of the game datagrams
 * ({@link org.fogofwarlabs.sc4j.engine.net.lobby.NetworkGameStart}). A game with a lobby of its own implements the source of the start
 * ({@link org.fogofwarlabs.sc4j.engine.net.lobby.GameStartSource}) and creates the start itself.
 */
package org.fogofwarlabs.sc4j.engine.net.lobby;
