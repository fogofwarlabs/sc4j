/**
 * Defines the foundations of the network layer.
 * <p>
 * {@link org.fogofwarlabs.sc4j.net.DatagramLink} sends datagrams of any address type, each with its maximum datagram length, and
 * {@link org.fogofwarlabs.sc4j.net.DatagramPorts} shares one link by port. {@link org.fogofwarlabs.sc4j.net.GameNetwork} is the network a
 * game's protocols run on: its ports, the wire form of its addresses ({@link org.fogofwarlabs.sc4j.net.AddressCodec}), the reachability of
 * its peers ({@link org.fogofwarlabs.sc4j.net.PeerReachability}) and whether it authenticates its datagrams itself.
 * {@link org.fogofwarlabs.sc4j.net.AuthenticatedDatagramLink} tags the datagrams of a network that does not with the room key.
 * {@link org.fogofwarlabs.sc4j.net.NetworkAddress} is an IP address with a port and {@link org.fogofwarlabs.sc4j.net.LocalInterface} a
 * network interface of this machine. {@link org.fogofwarlabs.sc4j.net.FirewallState} is what its firewall does with connections other
 * computers start. {@link org.fogofwarlabs.sc4j.net.NetworkClock} times the timeouts and resends, and
 * {@link org.fogofwarlabs.sc4j.net.LatencyEstimate} holds the measured or estimated round trip time to a peer.
 * {@link org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork} and {@link org.fogofwarlabs.sc4j.net.DelayedDatagramLink} are the links of tests,
 * with the latency, jitter and loss of {@link org.fogofwarlabs.sc4j.net.LinkConditions}.
 * <p>
 * The subpackages hold the layers above: the local network over one UDP socket ({@code udp}), the reliable stream ({@code reliable}), the
 * transfer of payloads ({@code transfer}), the room directory of every network ({@code discovery}) and the sockets of a mod ({@code access}).
 * Each layer is usable alone: a reliable stream needs only a link, a transfer only a link and a clock. The game layer (the lockstep
 * transport, the room and its lobby, the headless network game) is in the module {@code sc4j-engine-net}, the Beacon.Link network in
 * {@code sc4j-beaconlink-api}.
 * <p>
 * The package holds no simulation code: it reads a clock and the operating system's sockets.
 */
package org.fogofwarlabs.sc4j.net;
