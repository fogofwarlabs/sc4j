/**
 * Defines the headless room of a network game over the engine lobby and network game: one machine's room on any network
 * ({@link org.fogofwarlabs.sc4j.engine.net.room.RoomSession}) with the ready stage before the first tick and the recording of the started game,
 * hosted or joined through the machine's {@link org.fogofwarlabs.sc4j.engine.net.room.RoomSessionFactory} over the games of its rooms
 * ({@link org.fogofwarlabs.sc4j.engine.net.room.RoomGames}), the chat of the running game ({@link org.fogofwarlabs.sc4j.engine.net.room.GameChat}),
 * the machine's settings of its network games with the turn rates of a game's tick rate
 * ({@link org.fogofwarlabs.sc4j.engine.net.room.NetworkGameSettings}) and the mod data of a room's published description
 * ({@link org.fogofwarlabs.sc4j.engine.net.room.RoomModData}). A client scene or a headless task drives the room from its loop.
 */
package org.fogofwarlabs.sc4j.engine.net.room;
