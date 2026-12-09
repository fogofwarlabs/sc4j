/**
 * Defines the foundations of the network layer: datagram links of any address type ({@link org.fogofwarlabs.sc4j.net.DatagramLink}, each with
 * its maximum datagram length), the sharing of one link by port ({@link org.fogofwarlabs.sc4j.net.DatagramPorts}), the game network that a
 * game's protocols run on ({@link org.fogofwarlabs.sc4j.net.GameNetwork}: ports, the wire form of its addresses
 * ({@link org.fogofwarlabs.sc4j.net.AddressCodec}), the reachability of its peers ({@link org.fogofwarlabs.sc4j.net.PeerReachability}) and
 * whether it authenticates its datagrams itself), the room key tag of the datagrams of a network that does not
 * ({@link org.fogofwarlabs.sc4j.net.AuthenticatedDatagramLink}), the clock of the timeouts and resends
 * ({@link org.fogofwarlabs.sc4j.net.NetworkClock}), the estimated round trip time to a peer before a channel to it exists
 * ({@link org.fogofwarlabs.sc4j.net.LatencyEstimate}) and the in-memory and delayed links of tests
 * ({@link org.fogofwarlabs.sc4j.net.InMemoryDatagramNetwork}, {@link org.fogofwarlabs.sc4j.net.DelayedDatagramLink}) with their latency, jitter
 * and loss ({@link org.fogofwarlabs.sc4j.net.LinkConditions}).
 * <p>
 * The layers above are in the subpackages: the local network over one UDP socket ({@code udp}), the reliable stream ({@code reliable}), the
 * transfer of payloads ({@code transfer}) and the room directory of every network ({@code discovery}). Each layer is usable alone: a reliable
 * stream needs only a link, a transfer only a link and a clock. The module holds no simulation: the game layer (the lockstep transport, the room
 * and its lobby, the headless network game) is in the module {@code sc4j-engine-net}, the Beacon.Link network in {@code sc4j-beaconlink-api}.
 * <p>
 * The network is not a simulation package: it reads a clock and the operating system's sockets.
 */
package org.fogofwarlabs.sc4j.net;
