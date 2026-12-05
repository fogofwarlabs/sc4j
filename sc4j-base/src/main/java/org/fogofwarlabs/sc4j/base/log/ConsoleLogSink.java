package org.fogofwarlabs.sc4j.base.log;

import org.jetbrains.annotations.NotNull;

import java.io.PrintStream;

/**
 * Writes log lines to the console: errors and warnings to the standard error stream, other levels to the standard output.
 * {@link Logging} attaches {@link #INSTANCE} at start.
 */
public final class ConsoleLogSink implements LogSink {
    /**
     * The console sink of the process.
     */
    public static final @NotNull ConsoleLogSink INSTANCE = new ConsoleLogSink();

    private ConsoleLogSink() {
    }

    /**
     * Writes one formatted line.
     *
     * @param level the message level
     * @param line  the formatted line without its terminator
     * @implSpec Prints the line to {@link System#err} for {@link LogLevel#WARNING} and above, to {@link System#out} otherwise.
     */
    @Override
    public void write(@NotNull LogLevel level, @NotNull String line) {
        PrintStream console = level.getPriority() >= LogLevel.WARNING.getPriority() ? System.err : System.out;

        console.println(line);
    }
}
