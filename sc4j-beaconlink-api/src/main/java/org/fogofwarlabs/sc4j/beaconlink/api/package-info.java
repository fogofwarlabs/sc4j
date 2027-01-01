/**
 * Defines the interfaces of Beacon.Link, the network of nodes that anyone runs, shared by the launcher, the runtime and a mod.
 * <p>
 * A session ({@link org.fogofwarlabs.sc4j.beaconlink.api.BeaconLinkSession}) registers at the run's seeds and at learned peers and learns
 * the observed address. It publishes rooms ({@link org.fogofwarlabs.sc4j.beaconlink.api.HostedRoom}) and searches the topic of the run's mod
 * ({@link org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomSearch}); a search tells the joinable rooms of the run's session identity from the
 * rooms of the mod's other versions and estimates the round trip time to each host ({@link org.fogofwarlabs.sc4j.net.LatencyEstimate}).
 * {@link org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomDirectory} offers these on the room directory types of every network, and
 * {@link org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomNetwork} shares one session between the room list and the hosted and joined rooms.
 * <p>
 * Channels ({@link org.fogofwarlabs.sc4j.beaconlink.api.ParticipantChannel}) connect two participants, directly or through a third
 * participant; joining a room opens a channel to its host, which checks the session identity. The overlay
 * ({@link org.fogofwarlabs.sc4j.beaconlink.api.LinkOverlay}) carries datagrams over those channels, and the game network of a session
 * ({@link org.fogofwarlabs.sc4j.beaconlink.api.LinkNetwork}) offers it to the engine's lobby, lockstep transport and payload transfer, the
 * same protocols as on a local network. Failures are values a client shows by their text keys. A session's community part (presence,
 * chat channels shared by every mod, whispers, friends) is in the subpackage {@code community}.
 * <p>
 * The Beacon.Link client (module {@code sc4j-beaconlink}) implements {@link org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink}; the runtime
 * gives a mod that implementation in the services of a mod's run ({@code ModServices#findBeaconLink()}). This module holds no implementation
 * and no simulation: it depends on the network layer only.
 * <p>
 * A session is driven by its owner's thread: {@link org.fogofwarlabs.sc4j.beaconlink.api.BeaconLinkSession#poll()} receives the waiting
 * datagrams, resends and times out requests, refreshes registrations and rooms, and carries out the channels' work. Nodes carry no game
 * traffic: they relay the signed signals that open a channel, and the channel's datagrams go between the participants.
 */
package org.fogofwarlabs.sc4j.beaconlink.api;
