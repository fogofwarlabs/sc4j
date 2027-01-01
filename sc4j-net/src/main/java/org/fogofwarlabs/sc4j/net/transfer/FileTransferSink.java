package org.fogofwarlabs.sc4j.net.transfer;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.base.file.LocalFile;
import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Takes the bytes of a payload into a file ({@link TransferSink}): the file is created when it does not exist, and the bytes it holds are the
 * bytes a download resumes after. The file is open and locked against other sinks, in this process or another, until the sink is closed.
 */
public final class FileTransferSink implements TransferSink {
    /**
     * Opens a file as a sink that takes any number of bytes.
     *
     * @param file the file, created when it does not exist
     * @return the created {@link FileTransferSink} instance
     * @throws IOException if the file cannot be opened or another sink holds it
     */
    public static @NotNull FileTransferSink open(@NotNull LocalFile file) throws IOException {
        return open(file, Long.MAX_VALUE);
    }

    /**
     * Opens a file as a sink that takes at most a number of bytes.
     *
     * @param file          the file, created when it does not exist
     * @param maximumLength the most bytes the sink takes
     * @return the created {@link FileTransferSink} instance
     * @throws IOException if the file cannot be opened or another sink holds it
     */
    @OpenToMods("Uses LocalFile of the run.")
    public static @NotNull FileTransferSink open(@NotNull LocalFile file, long maximumLength) throws IOException {
        Path path = file.resolvePath(true);
        FileChannel channel = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
        FileLock lock;

        try {
            lock = channel.tryLock();
        } catch (OverlappingFileLockException exception) {
            // A sink of this process holds the file.
            lock = null;
        } catch (IOException | RuntimeException exception) {
            IgnoreException.execute(
                    channel::close
            );

            throw exception;
        }

        if (lock == null) {
            IgnoreException.execute(
                    channel::close
            );

            throw Exceptions.newIOException("Another sink holds the file {0}.", file);
        }

        return new FileTransferSink(channel, maximumLength);
    }


    private final @NotNull FileChannel channel;
    private final long maximumLength;

    private FileTransferSink(@NotNull FileChannel channel, long maximumLength) {
        this.channel       = channel;
        this.maximumLength = maximumLength;
    }

    /**
     * @return the file's size in bytes
     * @throws IOException if the size cannot be read
     */
    @OpenToMods("The file it was opened for.")
    @Override
    public long getLength() throws IOException {
        return this.channel.size();
    }

    /**
     * @return the most bytes the sink takes
     */
    @Override
    public long getMaximumLength() {
        return this.maximumLength;
    }


    /**
     * Reads file bytes into a buffer: as many as the buffer has room for, from its position to its limit.
     *
     * @param offset the offset of the first byte in the file
     * @param target the buffer that receives the bytes
     * @throws IOException if the bytes cannot be read or the file ends before the buffer is full
     */
    @OpenToMods("The file it was opened for.")
    @Override
    public void read(long offset, @NotNull ByteBuffer target) throws IOException {
        FileTransferSource.readFully(this.channel, offset, target);
    }

    /**
     * Appends bytes at the file's end.
     *
     * @param data the bytes, read from their position to their limit
     * @throws IOException if the bytes cannot be written or the file would hold more than the sink takes
     */
    @OpenToMods("The file it was opened for.")
    @Override
    public void write(@NotNull ByteBuffer data) throws IOException {
        long position = this.channel.size();

        if (data.remaining() > this.maximumLength - position) {
            throw Exceptions.newIOException("The sink takes at most {0} bytes.", this.maximumLength);
        }

        while (data.hasRemaining()) {
            position += this.channel.write(data, position);
        }
    }

    /**
     * Empties the file.
     *
     * @throws IOException if the file cannot be emptied
     */
    @OpenToMods("The file it was opened for.")
    @Override
    public void truncate() throws IOException {
        this.channel.truncate(0);
    }

    /**
     * Closes the file and releases its lock.
     *
     * @throws IOException if the file cannot be closed
     */
    @Override
    public void close() throws IOException {
        this.channel.close();
    }
}
