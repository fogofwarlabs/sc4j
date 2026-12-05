/**
 * Defines the room directory of a network: a host publishes its game room ({@link org.fogofwarlabs.sc4j.net.discovery.RoomDescription},
 * {@link org.fogofwarlabs.sc4j.net.discovery.PublishedRoom}), a client searches the rooms of its mod
 * ({@link org.fogofwarlabs.sc4j.net.discovery.RoomSearch}, {@link org.fogofwarlabs.sc4j.net.discovery.FoundRoom}) and joins one
 * ({@link org.fogofwarlabs.sc4j.net.discovery.RoomJoin}; a refusal is a {@link org.fogofwarlabs.sc4j.net.discovery.JoinRefusal}), the same
 * types on every network ({@link org.fogofwarlabs.sc4j.net.discovery.RoomDirectory}); the directory of a local network queries the broadcast
 * addresses on the discovery port ({@link org.fogofwarlabs.sc4j.net.discovery.LanRoomDirectory}). A room screen keeps its list over any
 * directory ({@link org.fogofwarlabs.sc4j.net.discovery.RoomList}).
 */
package org.fogofwarlabs.sc4j.net.discovery;
