/**
 * Defines the engine's reliable delivery over a datagram link: an ordered, acknowledged and resent byte stream to one remote end
 * ({@link org.fogofwarlabs.sc4j.net.reliable.ReliableStream}), the streams of one link by remote end with the streams remote ends open
 * ({@link org.fogofwarlabs.sc4j.net.reliable.ReliablePort}), the messages framed on a stream
 * ({@link org.fogofwarlabs.sc4j.net.reliable.MessageFraming}) and the round trip estimate with the retransmission timeout that the
 * stream, the lockstep transport and the transfer of payloads use ({@link org.fogofwarlabs.sc4j.net.reliable.RoundTripEstimator}).
 */
package org.fogofwarlabs.sc4j.net.reliable;
