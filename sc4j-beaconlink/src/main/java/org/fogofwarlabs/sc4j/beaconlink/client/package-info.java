/**
 * Defines the Beacon.Link client: the run setup from the command line (account, configured nodes and shared peers file,
 * {@link org.fogofwarlabs.sc4j.beaconlink.client.ClientSetup}), sessions with several nodes (registration with the address token, refresh,
 * observed address, resend and timeout), room publication, refresh and withdrawal, room searches by mod fingerprint
 * ({@link org.fogofwarlabs.sc4j.beaconlink.client.BeaconLinkClient}), and the community part: presence, chat channels, whispers and friends
 * through the session's home nodes. {@link org.fogofwarlabs.sc4j.beaconlink.client.ClientBeaconLink} implements the engine's Beacon.Link
 * interface that the runtime gives a mod. Nodes carry no game traffic.
 */
package org.fogofwarlabs.sc4j.beaconlink.client;
