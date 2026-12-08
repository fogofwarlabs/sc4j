package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.net.transfer.ByteArrayTransferSink;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Receives a map in memory ({@link MapReceiver}), up to a largest length, and hands its contents to a keeper once it is complete: for maps
 * small enough to be held as a whole. Its bytes are dropped when it is closed, so a later download of the map starts from the beginning.
 */
public final class MemoryMapReceiver implements MapReceiver {
    /**
     * Keeps the contents of a received map.
     */
    @FunctionalInterface
    public interface Keeper {
        /**
         * Keeps the contents of a received map.
         *
         * @param contents the map file contents, which have the map reference's digest
         * @throws IOException if the contents are no map of the game's format or cannot be kept
         */
        void keep(byte @NotNull [] contents) throws IOException;
    }


    private final @NotNull ByteArrayTransferSink sink;
    private final @NotNull Keeper keeper;

    /**
     * Creates an empty {@link MemoryMapReceiver} instance.
     *
     * @param maximumLength the most bytes the receiver takes
     * @param keeper        the keeper of the complete contents
     */
    public MemoryMapReceiver(int maximumLength, @NotNull Keeper keeper) {
        this.sink   = new ByteArrayTransferSink(maximumLength);
        this.keeper = keeper;
    }

    /**
     * @return the number of bytes held, from the map's start
     */
    @Override
    public long getLength() {
        return this.sink.getLength();
    }

    /**
     * @return the most bytes the receiver takes
     */
    @Override
    public long getMaximumLength() {
        return this.sink.getMaximumLength();
    }


    /**
     * Reads held bytes into a buffer: as many as the buffer has room for, from its position to its limit.
     *
     * @param offset the offset of the first byte
     * @param target the buffer that receives the bytes
     * @throws IOException if the held bytes end before the buffer is full
     */
    @Override
    public void read(long offset, @NotNull ByteBuffer target) throws IOException {
        this.sink.read(offset, target);
    }

    /**
     * Appends bytes after the held ones.
     *
     * @param data the bytes, read from their position to their limit
     * @throws IOException if the receiver would hold more than it takes
     */
    @Override
    public void write(@NotNull ByteBuffer data) throws IOException {
        this.sink.write(data);
    }

    /**
     * Drops every held byte.
     */
    @Override
    public void truncate() {
        this.sink.truncate();
    }

    /**
     * Hands the received contents to the keeper.
     *
     * @throws IOException if the keeper cannot keep the contents
     */
    @Override
    public void keep() throws IOException {
        this.keeper.keep(this.sink.toByteArray());
    }
}
