/**
 * Defines the engine's lockstep transport over a datagram link ({@link org.fogofwarlabs.sc4j.engine.net.transport.DatagramLockstepTransport},
 * a {@link org.fogofwarlabs.sc4j.engine.net.transport.NetworkTransport}): the transport-independent turn barrier of the lockstep core with
 * departures, waiting and the drop agreement, a delivery of the local turns through lost datagrams
 * ({@link org.fogofwarlabs.sc4j.engine.net.transport.ResendDelivery} for turn-based sessions,
 * {@link org.fogofwarlabs.sc4j.engine.net.transport.RedundantDelivery} with the participants' timing for tick-stamped inputs), the fragments
 * of long turns, the departure protocol and the wire codec, timed by its
 * {@link org.fogofwarlabs.sc4j.engine.net.transport.TransportTimeouts}. The transport runs the same way on every network; the network supplies
 * the link and the reachability of the participants ({@link org.fogofwarlabs.sc4j.engine.net.transport.PeerRoute}: a participant and its
 * address). The {@link org.fogofwarlabs.sc4j.engine.net.transport.SimulatedLockstepNetwork} runs the transports of every participant inside
 * one process over links with their own latency, jitter and loss, for headless tests.
 */
package org.fogofwarlabs.sc4j.engine.net.transport;
