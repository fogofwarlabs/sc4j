package org.fogofwarlabs.sc4j.base.log;

import org.fogofwarlabs.sc4j.base.permission.ClosedToMods;
import org.jetbrains.annotations.NotNull;

import java.io.Closeable;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/**
 * Appends log lines to a file that rolls over by size: {@code name.log} becomes {@code name.1.log}, which becomes
 * {@code name.2.log}, and the oldest beyond the kept count is deleted. A program attaches it with {@link Logging#addSink} and closes it
 * after {@link Logging#removeSink}.
 */
@ClosedToMods("The engine keeps the logs.")
public final class RollingLogFile implements LogSink, Closeable {
    /**
     * The file name of the current log of {@link #open}; rolled files insert their index, as {@code sc4j.1.log}.
     */
    public static final @NotNull String FILE_NAME = "sc4j.log";
    /**
     * The number of log files {@link #open} keeps, including the current one.
     */
    public static final int FILE_COUNT = 5;
    /**
     * The size in bytes at which the current log of {@link #open} rolls over.
     */
    public static final long FILE_SIZE_LIMIT = 10L * 1024 * 1024;

    /**
     * Opens {@value #FILE_NAME} in a directory, rolling it at {@link #FILE_SIZE_LIMIT} bytes and keeping {@link #FILE_COUNT} files.
     *
     * @param directory the log directory, created if absent
     * @return the opened {@link RollingLogFile} instance
     * @throws IOException if the directory or the file cannot be opened
     */
    public static @NotNull RollingLogFile open(@NotNull Path directory) throws IOException {
        return new RollingLogFile(directory, FILE_NAME, FILE_COUNT, FILE_SIZE_LIMIT);
    }


    private final @NotNull Path directory;
    private final @NotNull String baseName;
    private final @NotNull String extension;

    private final int fileCount;
    private final long sizeLimit;

    private long size;
    private @NotNull Writer writer;

    /**
     * Creates a {@link RollingLogFile} instance that appends to the current file of a directory.
     *
     * @param directory the log directory, created if absent
     * @param fileName  the file name of the current log
     * @param fileCount the number of files kept, including the current one
     * @param sizeLimit the size in bytes at which the current file rolls over
     * @throws IOException if the directory or the file cannot be opened
     */
    public RollingLogFile(@NotNull Path directory, @NotNull String fileName, int fileCount, long sizeLimit) throws IOException {
        int dot = fileName.lastIndexOf('.');

        this.directory = directory;
        this.baseName  = dot < 0 ? fileName : fileName.substring(0, dot);
        this.extension = dot < 0 ? "" : fileName.substring(dot);

        this.fileCount = fileCount;
        this.sizeLimit = sizeLimit;

        Files.createDirectories(directory);

        Path current = this.getPath(0);

        this.size   = Files.exists(current) ? Files.size(current) : 0;
        this.writer = Files.newBufferedWriter(current, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    /**
     * @return the path of the current log file
     */
    public @NotNull Path getCurrentFile() {
        return this.getPath(0);
    }

    private @NotNull Path getPath(int index) {
        return this.directory.resolve(index == 0 ? this.baseName + this.extension : this.baseName + '.' + index + this.extension);
    }


    /**
     * Writes one formatted line.
     *
     * @param level the message level
     * @param line  the formatted line without its terminator
     * @throws IOException if the line cannot be written; {@link Logging} then detaches the sink
     * @implSpec Appends the line and flushes it, rolling the files first when the line would take the current file over its size limit.
     */
    @Override
    public void write(@NotNull LogLevel level, @NotNull String line) throws IOException {
        String text = line + System.lineSeparator();
        int byteLength = text.getBytes(StandardCharsets.UTF_8).length;

        if (this.size > 0 && this.size + byteLength > this.sizeLimit) {
            this.roll();
        }

        this.writer.write(text);
        this.writer.flush();

        this.size += byteLength;
    }

    private void roll() throws IOException {
        int oldestIndex = this.fileCount - 1;

        this.writer.close();
        Files.deleteIfExists(this.getPath(oldestIndex));

        for (int index = oldestIndex - 1; index >= 0; index--) {
            Path source = this.getPath(index);

            if (Files.exists(source)) {
                Files.move(source, this.getPath(index + 1), StandardCopyOption.REPLACE_EXISTING);
            }
        }

        this.size   = 0;
        this.writer = Files.newBufferedWriter(this.getPath(0), StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }


    /**
     * Closes the current file; a close failure is ignored.
     */
    @Override
    public void close() {
        try {
            this.writer.close();
        } catch (IOException ignored) {
            // The file is abandoned either way.
        }
    }
}
