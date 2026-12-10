package org.fogofwarlabs.sc4j.engine.net.lobby;

import org.fogofwarlabs.sc4j.net.transfer.FileTransferSink;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Receives a map into a file ({@link MapReceiver}) of at most a largest length and hands the complete file to a {@link Keeper}.
 * <p>
 * The download resumes after the bytes the file holds when it is opened. The file is locked against other receivers until the receiver is
 * closed, and deleted after the keeper unless the keeper moved it. Closing without keeping leaves the file for a later receiver of the map,
 * except that an empty file, or one whose writing or emptying failed, is deleted.
 */
public final class FileMapReceiver implements MapReceiver {
    /**
     * Keeps a received map file.
     */
    @FunctionalInterface
    public interface Keeper {
        /**
         * Keeps a received map file, for example by moving it to the game's maps.
         *
         * @param file the complete, closed file with the map reference's digest; deleted after the call unless it was moved
         * @throws IOException if the file is no map of the game's format or cannot be kept
         */
        void keep(@NotNull Path file) throws IOException;
    }

    /**
     * Creates a {@link FileMapReceiver} instance that opens a file and receives a map into it.
     *
     * @param file          the file, created when it does not exist
     * @param maximumLength the most bytes the file takes
     * @param keeper        the keeper of the complete file
     * @return the created {@link FileMapReceiver} instance
     * @throws IOException if the file cannot be opened or another receiver holds it
     */
    public static @NotNull FileMapReceiver open(@NotNull Path file, long maximumLength, @NotNull Keeper keeper) throws IOException {
        return new FileMapReceiver(file, FileTransferSink.open(file, maximumLength), keeper);
    }


    private final @NotNull Path file;
    private final @NotNull FileTransferSink sink;
    private final @NotNull Keeper keeper;

    private boolean damaged;
    private boolean released;

    private FileMapReceiver(@NotNull Path file, @NotNull FileTransferSink sink, @NotNull Keeper keeper) {
        this.file   = file;
        this.sink   = sink;
        this.keeper = keeper;

        this.damaged  = false;
        this.released = false;
    }

    /**
     * @return the file the map is received into
     */
    public @NotNull Path getFile() {
        return this.file;
    }

    /**
     * @return the file's size in bytes
     * @throws IOException if the size cannot be read
     */
    @Override
    public long getLength() throws IOException {
        return this.sink.getLength();
    }

    /**
     * @return the most bytes the file takes
     */
    @Override
    public long getMaximumLength() {
        return this.sink.getMaximumLength();
    }


    /**
     * Reads file bytes into a buffer: as many as the buffer has room for, from its position to its limit.
     *
     * @param offset the offset of the first byte in the file
     * @param target the buffer that receives the bytes
     * @throws IOException if the bytes cannot be read or the file ends before the buffer is full
     */
    @Override
    public void read(long offset, @NotNull ByteBuffer target) throws IOException {
        this.sink.read(offset, target);
    }

    /**
     * Appends bytes at the file's end. After a failed write, closing the receiver deletes the file.
     *
     * @param data the bytes, read from their position to their limit
     * @throws IOException if the bytes cannot be written or the file would hold more than it takes
     */
    @Override
    public void write(@NotNull ByteBuffer data) throws IOException {
        try {
            this.sink.write(data);
        } catch (IOException exception) {
            this.damaged = true;

            throw exception;
        }
    }

    /**
     * Empties the file. After a failed emptying, closing the receiver deletes the file.
     *
     * @throws IOException if the file cannot be emptied
     */
    @Override
    public void truncate() throws IOException {
        try {
            this.sink.truncate();
        } catch (IOException exception) {
            this.damaged = true;

            throw exception;
        }
    }

    /**
     * Closes the file and hands it to the keeper, then deletes the file unless the keeper moved it.
     *
     * @throws IOException if the file cannot be closed or the keeper cannot keep it
     */
    @Override
    public void keep() throws IOException {
        this.released = true;
        this.sink.close();

        try {
            this.keeper.keep(this.file);
        } finally {
            Files.deleteIfExists(this.file);
        }
    }

    /**
     * Closes the file and releases its lock. An empty file, or one whose writing or emptying failed, is deleted before the lock is released;
     * any other file stays for a later receiver of the map. Does nothing when called again or after {@link #keep()}.
     *
     * @throws IOException if the file cannot be deleted or closed
     */
    @Override
    public void close() throws IOException {
        if (this.released) {
            return;
        }

        this.released = true;

        try {
            if (this.damaged || this.sink.getLength() == 0L) {
                Files.deleteIfExists(this.file);
            }
        } finally {
            this.sink.close();
        }
    }
}
