package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.net.transfer.TransferSink;

import java.io.IOException;

/**
 * Receives a map a joiner misses ({@link LobbyMaps#createReceiver}): the sink the map's download writes into, which takes at most
 * {@link #getMaximumLength()} bytes, and what keeps the map once it is complete. The bytes a receiver holds when the download starts are the
 * bytes it resumes after. The lobby closes the receiver once the download ended, whether the map was kept or not. Before that it empties the
 * receiver ({@link #truncate()}) when the received bytes are known bad: the contents fail the digest, the map is larger than the receiver
 * takes, or the receiver could not be read or written. A receiver closed without keeping its map decides what becomes of the bytes it holds:
 * {@link FileMapReceiver} leaves them for a later download of the map to resume, {@link MemoryMapReceiver} drops them.
 * <p>
 * The engine's receivers are {@link FileMapReceiver}, which holds a map of any size in a file, and {@link MemoryMapReceiver}.
 */
public interface MapReceiver extends TransferSink {
    /**
     * Keeps the received map: the download is complete and its bytes have the map reference's digest. The lobby calls it at most once, before
     * it closes the receiver.
     *
     * @throws IOException if the map is no map of the game's format or cannot be kept; the map then stays missing
     */
    void keep() throws IOException;
}
