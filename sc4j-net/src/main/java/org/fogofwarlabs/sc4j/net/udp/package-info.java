/**
 * Defines the engine's local network: UDP datagram endpoints ({@link org.fogofwarlabs.sc4j.net.udp.DatagramEndpoint},
 * {@link org.fogofwarlabs.sc4j.net.udp.UdpDatagramEndpoint} with its {@link org.fogofwarlabs.sc4j.net.udp.EndpointSettings}) and the game network
 * over one socket that the room discovery, the lobby, the lockstep transport and the transfer share by port
 * ({@link org.fogofwarlabs.sc4j.net.udp.LanNetwork}), with the wire form of network addresses
 * ({@link org.fogofwarlabs.sc4j.net.udp.NetworkAddressCodec}).
 */
package org.fogofwarlabs.sc4j.net.udp;
