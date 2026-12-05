/**
 * Defines the interfaces of Beacon.Link, the network of nodes that anyone runs, that the launcher, the runtime and a mod share: a session that
 * registers at the nodes of the command line and learns the observed address ({@link org.fogofwarlabs.sc4j.beaconlink.api.BeaconLinkSession}),
 * rooms the mod publishes ({@link org.fogofwarlabs.sc4j.beaconlink.api.HostedRoom}) and room searches in the topic of the run's mod, which tell
 * the joinable rooms of the run's session identity from the rooms of the mod's other versions
 * ({@link org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomSearch}) with the estimated round trip time to each host
 * ({@link org.fogofwarlabs.sc4j.net.LatencyEstimate}), all on the room directory types of every network
 * ({@link org.fogofwarlabs.sc4j.beaconlink.api.LinkRoomDirectory}), and channels to other participants
 * ({@link org.fogofwarlabs.sc4j.beaconlink.api.ParticipantChannel}): to a room's host when joining a room (the host checks the engine version and
 * the session identity), or to another participant, directly or through a third participant, and the overlay over those channels
 * ({@link org.fogofwarlabs.sc4j.beaconlink.api.LinkOverlay}), which the game network of a session
 * ({@link org.fogofwarlabs.sc4j.beaconlink.api.LinkNetwork}) offers to the engine's lobby, lockstep transport and transfer of payloads, the same
 * protocols as on a local network. Failures are values a client shows by their translation keys. A session's community part (presence, chat
 * channels shared by every mod, whispers, friends) is in the subpackage {@code community}.
 * <p>
 * The Beacon.Link client (module {@code sc4j-beaconlink}) implements {@link org.fogofwarlabs.sc4j.beaconlink.api.BeaconLink}; the runtime gives
 * a mod that implementation in the services of a mod run ({@code ModServices#findBeaconLink()}). This module holds no implementation and no
 * simulation: it depends on the network layer only.
 * <p>
 * A session is driven by its owner's thread: {@link org.fogofwarlabs.sc4j.beaconlink.api.BeaconLinkSession#poll()} receives the
 * waiting datagrams, resends and times out requests, refreshes registrations and rooms, and carries out the channels' work. Nodes carry no
 * game traffic: they relay the signed signals that open a channel, and the channel's datagrams go between the participants.
 */
package org.fogofwarlabs.sc4j.beaconlink.api;
