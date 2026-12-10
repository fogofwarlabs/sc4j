package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.net.transfer.TransferSink;

import java.io.IOException;

/**
 * Receives a map a joiner misses ({@link LobbyMaps#createReceiver}): the sink the map's download writes into, up to
 * {@link #getMaximumLength()} bytes, and the keeper of the complete map. The download resumes after the bytes the receiver holds when it starts.
 * <p>
 * The lobby closes the receiver once the download ended, whether the map was kept or not. Before that it empties the receiver
 * ({@link #truncate()}) when the contents fail the digest, the map is larger than the receiver takes, or the receiver could not be read or
 * written. A receiver closed without keeping its map decides what becomes of its bytes: {@link FileMapReceiver} keeps them for a later
 * download of the map, {@link MemoryMapReceiver} drops them.
 */
public interface MapReceiver extends TransferSink {
    /**
     * Keeps the received map, whose complete bytes have the map reference's digest. The lobby calls it at most once, before it closes the
     * receiver. A map that cannot be kept stays missing.
     *
     * @throws IOException if the map is no map of the game's format or cannot be kept
     */
    void keep() throws IOException;
}
