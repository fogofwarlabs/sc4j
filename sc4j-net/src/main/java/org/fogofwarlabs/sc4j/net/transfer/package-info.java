/**
 * Defines the engine's transfer of payloads between peers ({@link org.fogofwarlabs.sc4j.net.transfer.TransferService}): maps,
 * replays, mod data or any other bytes a peer offers under a key ({@link org.fogofwarlabs.sc4j.net.transfer.TransferKey}) and another
 * peer requests into a sink ({@link org.fogofwarlabs.sc4j.net.transfer.TransferSink}), with the payload's size and digest
 * ({@link org.fogofwarlabs.sc4j.net.transfer.TransferPayload}), flow and congestion control, resume, verification, progress and
 * cancel ({@link org.fogofwarlabs.sc4j.net.transfer.TransferDownload}). The service runs over the datagram link of any network, by
 * default on the transfer port of a {@link org.fogofwarlabs.sc4j.net.GameNetwork}, at the rate of each peer's path
 * ({@link org.fogofwarlabs.sc4j.net.transfer.DatagramRate}).
 */
package org.fogofwarlabs.sc4j.net.transfer;
