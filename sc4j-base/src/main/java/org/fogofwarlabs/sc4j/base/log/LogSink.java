package org.fogofwarlabs.sc4j.base.log;

import org.fogofwarlabs.sc4j.base.permission.OpenToMods;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Receives the formatted lines of every logger: the console ({@link ConsoleLogSink}), a rolling file ({@link RollingLogFile}) or a sink
 * of an embedder or a test. {@link Logging#addSink} attaches a sink and {@link Logging#removeSink} detaches it; whoever attaches a sink
 * also closes it.
 * <p>
 * {@link Logging} calls {@link #write} under one lock, so a sink sees the lines of all threads one at a time and in order.
 */
public interface LogSink {
    /**
     * Writes one formatted line.
     *
     * @param level the message level
     * @param line  the formatted line without its terminator
     * @throws IOException if the line cannot be written; {@link Logging} then detaches the sink
     */
    @OpenToMods("Writes a line into the log of the run.")
    void write(@NotNull LogLevel level, @NotNull String line) throws IOException;
}
