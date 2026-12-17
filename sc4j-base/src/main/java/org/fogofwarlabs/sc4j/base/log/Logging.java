package org.fogofwarlabs.sc4j.base.log;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Holds the process-wide logging configuration: the level threshold and the registry of {@link LogSink}s that receive every formatted line.
 * <p>
 * A line is {@code yyyy-MM-dd HH:mm:ss.SSS LEVEL [thread] Logger - message}. The default threshold is {@link LogLevel#INFO} and the
 * registry starts with {@link ConsoleLogSink#INSTANCE}; a program adds its {@link RollingLogFile}, and an embedder or a test may remove the
 * console or add its own sink.
 */
public final class Logging {
    private static final @NotNull DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final @NotNull String LEVEL_FORMAT = "%-5s";

    private static final @NotNull Object LOCK = new Object();
    private static final @NotNull List<@NotNull LogSink> SINKS = new ArrayList<>(List.of(ConsoleLogSink.INSTANCE));

    private static volatile @NotNull LogLevel threshold = LogLevel.INFO;

    /**
     * @return the current threshold
     */
    public static @NotNull LogLevel getLevel() {
        return threshold;
    }

    /**
     * Sets the threshold: messages below it are dropped.
     *
     * @param level the new threshold
     */
    public static void setLevel(@NotNull LogLevel level) {
        threshold = level;
    }

    /**
     * @param level the message level
     * @return {@code true} if messages of the level are written, {@code false} otherwise
     */
    public static boolean isEnabled(@NotNull LogLevel level) {
        return level != LogLevel.OFF && level.getPriority() >= threshold.getPriority();
    }

    /**
     * @param sink the sink
     * @return {@code true} if the sink receives the lines, {@code false} otherwise
     */
    public static boolean hasSink(@NotNull LogSink sink) {
        synchronized (LOCK) {
            return SINKS.contains(sink);
        }
    }


    /**
     * Attaches a sink: it receives every line written after the call. A sink that is already attached stays attached once.
     *
     * @param sink the sink
     */
    public static void addSink(@NotNull LogSink sink) {
        synchronized (LOCK) {
            if (!SINKS.contains(sink)) {
                SINKS.add(sink);
            }
        }
    }

    /**
     * Detaches a sink; the caller that attached it closes it.
     *
     * @param sink the sink
     * @return {@code true} if the sink was attached, {@code false} otherwise
     */
    public static boolean removeSink(@NotNull LogSink sink) {
        synchronized (LOCK) {
            return SINKS.remove(sink);
        }
    }

    /**
     * Writes one formatted line to every attached sink; a sink whose write fails is detached and the failure is reported on the standard
     * error stream.
     *
     * @param level      the message level
     * @param loggerName the name of the writing logger
     * @param message    the formatted message
     */
    static void write(@NotNull LogLevel level, @NotNull String loggerName, @NotNull String message) {
        String line = TIME_FORMAT.format(LocalDateTime.now()) + ' ' + String.format(LEVEL_FORMAT, level.getTitle()) + " [" +
                      Thread.currentThread().getName() + "] " + loggerName + " - " + message;

        synchronized (LOCK) {
            Iterator<LogSink> sinks = SINKS.iterator();

            while (sinks.hasNext()) {
                LogSink sink = sinks.next();

                try {
                    sink.write(level, line);
                } catch (IOException exception) {
                    sinks.remove();
                    System.err.println("Log sink " + sink + " detached after a write failure: " + exception.getMessage());
                }
            }
        }
    }


    private Logging() {
    }
}
