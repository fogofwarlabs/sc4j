/**
 * Defines the headless driver of a network game ({@link org.fogofwarlabs.sc4j.engine.net.game.NetworkGame}): the network, the room's lobby,
 * the start, the game's transport and its session in the engine's order, with the departure of a machine that leaves; the mod gives the game
 * of a setup and its commands ({@link org.fogofwarlabs.sc4j.engine.game.GameSource}) and, where it differs from the engine defaults, the game
 * and message links, the transport's timing, the session's extension points and the recorder
 * ({@link org.fogofwarlabs.sc4j.engine.net.game.NetworkGameFactory}). The reliable messages between the participants of a running game
 * ({@link org.fogofwarlabs.sc4j.engine.net.game.PeerMessages}) and the stages they pass together before the first tick
 * ({@link org.fogofwarlabs.sc4j.engine.net.game.StartBarrier}) also work without the driver.
 */
package org.fogofwarlabs.sc4j.engine.net.game;
