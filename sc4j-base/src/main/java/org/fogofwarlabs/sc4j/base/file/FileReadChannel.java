package org.fogofwarlabs.sc4j.base.file;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.NonWritableChannelException;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Path;

/**
 * Reads a file at any position. An interrupt of a reading thread does not close it.
 */
final class FileReadChannel implements SeekableByteChannel {
    private static final int BLOCK_SIZE = 0x40000;

    private final @NotNull RandomAccessFile file;
    private byte @NotNull [] block;

    private volatile boolean open;

    /**
     * Creates a {@link FileReadChannel} instance.
     *
     * @param path the file
     * @throws IOException if the file cannot be opened
     */
    FileReadChannel(@NotNull Path path) throws IOException {
        this.file  = new RandomAccessFile(path.toFile(), "r");
        this.block = new byte[0];

        this.open = true;
    }

    /**
     * Reads bytes at the position into a buffer and moves the position behind them.
     *
     * @param target the buffer
     * @return the number of bytes read, or {@code -1} at the end of the file
     * @throws IOException if the channel is closed or the file cannot be read
     */
    @Override
    public synchronized int read(@NotNull ByteBuffer target) throws IOException {
        this.requireOpen();

        if (!target.hasRemaining()) {
            return 0;
        }

        if (target.hasArray()) {
            int count = this.file.read(target.array(), target.arrayOffset() + target.position(), target.remaining());

            if (count > 0) {
                target.position(target.position() + count);
            }

            return count;
        }

        int length = Math.min(target.remaining(), BLOCK_SIZE);

        if (this.block.length < length) {
            this.block = new byte[length];
        }

        int count = this.file.read(this.block, 0, length);

        if (count > 0) {
            target.put(this.block, 0, count);
        }

        return count;
    }

    /**
     * Refuses to write.
     *
     * @param source the buffer
     * @return nothing
     * @throws NonWritableChannelException if the method is called
     */
    @Override
    public int write(@NotNull ByteBuffer source) {
        throw new NonWritableChannelException();
    }

    /**
     * @return the position in bytes from the start of the file
     * @throws IOException if the channel is closed or the position cannot be read
     */
    @Override
    public synchronized long position() throws IOException {
        this.requireOpen();

        return this.file.getFilePointer();
    }

    /**
     * Sets the position. A read behind the end of the file reads nothing.
     *
     * @param position the position in bytes from the start of the file
     * @return this channel
     * @throws IOException              if the channel is closed or the position cannot be set
     * @throws IllegalArgumentException if the position is negative
     */
    @Override
    public synchronized @NotNull SeekableByteChannel position(long position) throws IOException {
        this.requireOpen();

        if (position < 0L) {
            throw Exceptions.newIllegalArgumentException("Invalid position: {0}", position);
        }

        this.file.seek(position);

        return this;
    }

    /**
     * @return the size of the file in bytes
     * @throws IOException if the channel is closed or the size cannot be read
     */
    @Override
    public synchronized long size() throws IOException {
        this.requireOpen();

        return this.file.length();
    }

    /**
     * Refuses to cut the file.
     *
     * @param size the size in bytes
     * @return nothing
     * @throws NonWritableChannelException if the method is called
     */
    @Override
    public @NotNull SeekableByteChannel truncate(long size) {
        throw new NonWritableChannelException();
    }

    /**
     * @return {@code true} if the channel is open, {@code false} otherwise
     */
    @Override
    public boolean isOpen() {
        return this.open;
    }

    private void requireOpen() throws ClosedChannelException {
        if (!this.open) {
            throw new ClosedChannelException();
        }
    }

    /**
     * Closes the channel. Closing again does nothing.
     *
     * @throws IOException if the file cannot be closed
     */
    @Override
    public void close() throws IOException {
        this.open = false;
        this.file.close();
    }
}
